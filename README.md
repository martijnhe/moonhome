# Moonhome

A home screen for the Google TV Streamer in the style of the [Moonfin](https://github.com/Moonfin-Client/Moonfin-Core)
Jellyfin client. No ads, no sponsored rows, no AI suggestions. It only talks to your own Jellyfin server.

Moonhome is its own code and not made by the Moonfin team; the colours, sizes and layout follow Moonfin's.

## What's on it

- **Setup** on the first start: choose a layout, connect Jellyfin, pick your apps. Run it again from
  Settings > Home screen
- **Three layouts**, also in Settings > Home screen: *Moonfin* (big banner, details under every row),
  *Compact* (Continue Watching on top, more rows at once) and *Simple* (big app icons, Continue Watching and For You)
- **Featured banner**: random films and series from your own library, in the Moonfin layout (can be turned off)
- **Apps**: round icons; hold OK on one to move, remove or uninstall it
- **Continue Watching**: Jellyfin and your other apps together, most recent first
- **Next Up** and **Latest** for each Jellyfin library
- **For You**: one row that mixes suggestions from your Jellyfin server with the ones streaming apps make for
  Android TV home screens. A title that several of them have is one card, and picking it asks where to watch.
  Apps only tell what they suggest, not everything they have, so a title can be on a service without showing it.
  The apps choose what they suggest, and not every app does. Pick which ones take part, Jellyfin included, in
  Settings > Home screen > For You
- **Search** through your apps and Jellyfin
- **Settings** in the same style, in Google TV's order. What only Google's settings app may change
  (Wi-Fi, accounts, pairing, resolution) is in the menu too, with an arrow, and opens Google's page
- **Hold Home** in any app to slide Settings over it; hold it again or press Back to close. Moonhome uses an
  accessibility service for this, which looks only at the Home button. Turn it off in Settings > Home screen
- **Screensaver**: pictures from your Jellyfin with a clock. Turn it on in Settings > Screensaver;
  turning it off puts the old one back

Jellyfin items play in Moonfin or the official Jellyfin app, whichever you have (pick in Settings).

Other apps get into Continue Watching in two ways:

- They share a list with Android TV. Those cards open the exact title. Not every service does this.
- Moonhome remembers what it saw playing, once it has played for a minute. Those cards open the app, not the
  title. How much a card shows depends on the app: title, picture and position if it gives them, otherwise
  just a card for the app. This list stays on the TV and can be turned off in Settings > Home screen. It only
  knows what you watched since Moonhome was installed.

## Preview on this computer

```
./preview.sh
./preview.sh stop
```

Arrow keys are the remote, Enter is OK, Esc or Backspace is Back. DemoFlix is a pretend streaming app:
play it for a minute and it turns up in Continue Watching. For the demo server connect to `10.0.2.2`, or type the
address of your real one. Ports 8096 and 30013 (TrueNAS) are tried by themselves; add any other, like `nas:1234`.

## Put it on the Streamer

You need:

- A Google TV or Android TV device with Android 9 or newer. Only tried on a Google TV Streamer with Android 14
- **[Moonfin](https://github.com/Moonfin-Client/Moonfin-Core)** on the TV, to play your Jellyfin titles: Moonhome shows them, but opens
  them in Moonfin. The official Jellyfin app works too. Without Jellyfin you need neither
- A Jellyfin server, if you want your own films and series on the home screen
- A computer with this folder and `adb`
- An APK: build it (below), or download one from [Releases](https://github.com/martijnhe/moonhome/releases) and put
  `APK=/path/to/moonhome.apk` in front of the install command

1. On the TV: Settings > System > About, press OK on "Android TV OS build" seven times.
2. Settings > System > Developer options > Wireless debugging: turn it on and choose "Pair device with pairing code".
3. `./tv.sh pair <ip:port> <code>`, then `./tv.sh connect <ip:port>` (the port on the main Wireless debugging screen, not the pairing one).
4. `./tv.sh install`, open Moonhome and try it. It also gives Moonhome the permissions for Continue Watching,
   the screensaver and the settings switches. The Home button still opens Google's home screen.
5. Happy? `./tv.sh make-home`. This switches off Google's home screen so the Home button opens Moonhome.

`./tv.sh restore` undoes step 5. Keep developer options on, because that's the way back. A big system update
may bring Google's home screen back; run step 5 again.

The microphone button on the remote belongs to Google, not to the home screen, so it still opens Google's assistant.

## Building

`JAVA_HOME=/opt/android-studio/jbr ./gradlew :app:assembleRelease`. It's signed with this computer's debug key
(`~/.android/debug.keystore`); updates need the same key.
