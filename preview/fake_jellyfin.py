#!/usr/bin/env python3
"""A pretend Jellyfin server with made-up films, for trying Moonhome without a real one.

Listens on this computer only. The emulator reaches it at 10.0.2.2:8096.
Quick Connect approves itself after a few seconds; demo / demo also signs in.
"""
import json, re, subprocess, time
from functools import lru_cache
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

T = 600_000_000
MOVIES = [("Harbour Lights", 2023, "Drama", "12", 7.8, 118), ("The Long Orbit", 2025, "Science Fiction", "PG-13", 8.2, 141),
          ("Paper Tigers Club", 2021, "Comedy", "PG", 6.9, 97), ("Under Northern Ice", 2024, "Thriller", "16", 7.4, 126),
          ("A Quiet Season", 2019, "Romance", "PG", 7.1, 109), ("Copper Canyon", 2022, "Western", "12", 7.0, 133),
          ("Nightjar", 2025, "Horror", "R", 6.8, 101), ("The Cartographer", 2020, "Adventure", "PG-13", 7.9, 129)]
SHOWS = [("Saltmarsh", 2022, "Crime", "16", 8.4), ("Station Eleven-B", 2024, "Science Fiction", "12", 8.0),
         ("The Bakers of Elm Street", 2020, "Comedy", "PG", 7.6), ("Low Tide", 2023, "Drama", "16", 7.7)]
PLOT = ("When an old promise resurfaces, a small crew has to choose between the life they built and the one they left "
        "behind. What starts as a simple favour becomes a journey none of them planned, across places that no longer "
        "appear on any map.")
state = {"pos": {"m1": 52, "m3": 61, "e0": 21, "e2": 9}, "played": set(), "polls": 0}


def base(i, name, year, genre, rating, score, kind):
    return {"Id": i, "Name": name, "Type": kind, "ProductionYear": year, "Genres": [genre, "Mystery"], "OfficialRating": rating,
            "CommunityRating": score, "Overview": PLOT, "ImageTags": {"Primary": "a", "Logo": "a"}, "BackdropImageTags": ["a"]}


def user(i, minutes):
    p = state["pos"].get(i, 0)
    day = 24 - sorted(state["pos"]).index(i) if i in state["pos"] else 1
    return {"PlaybackPositionTicks": p * T, "PlayedPercentage": 100 * p / minutes, "Played": i in state["played"],
            "LastPlayedDate": f"2026-12-{day:02d}T20:00:00.0000000Z"}


def movie(n):
    name, year, genre, rating, score, minutes = MOVIES[n]
    return base(f"m{n}", name, year, genre, rating, score, "Movie") | {"RunTimeTicks": minutes * T, "UserData": user(f"m{n}", minutes)}


def show(n):
    return base(f"s{n}", *SHOWS[n], "Series") | {"UserData": {}}


def episode(n):
    name, year, genre, rating, score = SHOWS[n]
    return {"Id": f"e{n}", "Name": ["The Causeway", "Signal Loss", "Proof", "Undertow"][n], "Type": "Episode", "SeriesName": name,
            "SeriesId": f"s{n}", "SeriesPrimaryImageTag": "a", "ParentIndexNumber": n + 1, "IndexNumber": 2 * n + 3,
            "ProductionYear": year, "Genres": [genre], "OfficialRating": rating, "CommunityRating": score, "Overview": PLOT,
            "ImageTags": {"Primary": "a"}, "ParentBackdropItemId": f"s{n}", "ParentBackdropImageTags": ["a"], "RunTimeTicks": 48 * T,
            "ParentLogoItemId": f"s{n}", "ParentLogoImageTag": "a", "UserData": user(f"e{n}", 48)}


MAKE = {"m": movie, "s": show, "e": episode}


@lru_cache(None)
def picture(item, kind):
    n = int(item[1:]) + {"m": 0, "s": 8, "e": 8}[item[0]]
    hue = (n * 47) % 360
    name = MAKE[item[0]](int(item[1:])).get("SeriesName") or MAKE[item[0]](int(item[1:]))["Name"]
    if kind == "Logo":
        return subprocess.run(["magick", "-background", "none", "-fill", "white", "-font", FONT, "-size", "660x230", "-gravity", "west",
                               f"caption:{name.upper()}", "png:-"], capture_output=True, check=True).stdout
    size = "400x600" if kind == "Primary" and item[0] != "e" else "1280x720"
    w, h = map(int, size.split("x"))
    cmd = ["magick", "-size", size, f"gradient:hsl({hue},45%,42%)-hsl({(hue + 50) % 360},60%,9%)",
           "-fill", f"hsla({(hue + 30) % 360},80%,75%,0.55)", "-draw", f"circle {w*.72},{h*.3} {w*.72},{h*.3 + w*.11}"]
    for k, light in enumerate((26, 17, 9)):
        y = h * (.62 + .13 * k)
        cmd += ["-fill", f"hsl({(hue + 40) % 360},40%,{light}%)", "-draw",
                f"polygon 0,{h} 0,{y + 40*((n+k)%3)} {w*.25},{y-60*((n+k)%2)} {w*.5},{y+50} {w*.78},{y-50} {w},{y+20} {w},{h}"]
    if size == "400x600":
        cmd += ["-fill", "white", "-font", FONT, "-pointsize", "44", "-gravity", "south", "-annotate", "+0+50", name.replace(" ", "\n", 1)]
    return subprocess.run(cmd + ["jpg:-"], capture_output=True, check=True).stdout


FONT = subprocess.run(["fc-match", "-f", "%{file}", "sans:bold"], capture_output=True, text=True).stdout


class Handler(BaseHTTPRequestHandler):
    def send(self, body, kind="application/json", code=200):
        data = body if isinstance(body, bytes) else json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def handle_any(self):
        length = int(self.headers.get("Content-Length") or 0)
        body = self.rfile.read(length)
        u = urlparse(self.path)
        q = {k: v[0] for k, v in parse_qs(u.query).items()}
        p = u.path
        items = lambda xs: self.send({"Items": xs})
        login = {"AccessToken": "demo-token", "User": {"Id": "u1", "Name": "Demo"}}
        if m := re.fullmatch(r"/Items/([mse]\d+)/Images/(\w+)", p):
            return self.send(picture(*m.groups()), "image/png" if m[2] == "Logo" else "image/jpeg")
        if p == "/System/Info/Public": return self.send({"ServerName": "Demo server", "Version": "12.4", "Id": "x"})
        if p == "/QuickConnect/Initiate": state["polls"] = 0; return self.send({"Secret": "s", "Code": "482913"})
        if p == "/QuickConnect/Connect": state["polls"] += 1; return self.send({"Authenticated": state["polls"] > 3})
        if p == "/Users/AuthenticateWithQuickConnect": return self.send(login)
        if p == "/Users/AuthenticateByName":
            d = json.loads(body)
            ok = d.get("Username") == "demo" and d.get("Pw") == "demo"
            return self.send(login if ok else {}, code=200 if ok else 401)
        if 'Token="demo-token"' not in (self.headers.get("Authorization") or ""): return self.send({}, code=401)
        if p == "/UserViews":
            return items([{"Id": "lm", "Name": "Movies", "CollectionType": "movies"}, {"Id": "ls", "Name": "Shows", "CollectionType": "tvshows"}])
        if p == "/UserItems/Resume": return items([MAKE[i[0]](int(i[1:])) for i in state["pos"]])
        if p == "/Shows/NextUp": return items([episode(1), episode(3)])
        if p == "/Items/Suggestions": return items([movie(5), show(2), movie(7), show(0), movie(4)])
        if p == "/Movies/Recommendations":
            return self.send([{"RecommendationType": "SimilarToRecentlyPlayed", "BaselineItemName": movie(1)["Name"], "Items": [movie(n) for n in (6, 2, 0)]}])
        if re.fullmatch(r"/Items/\w+/Similar", p): return items([show(3), show(1), show(2)])
        if p == "/Items/Latest": return self.send([movie(n) for n in range(8)] if q["parentId"] == "lm" else [show(n) for n in range(4)])
        if p == "/Items":
            every = [movie(n) for n in range(8)] + [show(n) for n in range(4)]
            if t := q.get("searchTerm"): return items([i for i in every if t.lower() in i["Name"].lower()])
            if "sortBy" not in q: return items(every)
            return items([every[i] for i in (1, 8, 3, 7, 9, 0)])
        if m := re.fullmatch(r"/UserPlayedItems/(\w+)", p): state["pos"].pop(m[1], None); return self.send({})
        if m := re.fullmatch(r"/UserItems/(\w+)/UserData", p): state["pos"].pop(m[1], None); return self.send({})
        self.send({}, code=404)

    do_GET = do_POST = handle_any


if __name__ == "__main__":
    print("Pretend Jellyfin on http://127.0.0.1:8096", flush=True)
    ThreadingHTTPServer(("127.0.0.1", 8096), Handler).serve_forever()
