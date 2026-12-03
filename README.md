# Mango Screen Cast For macOS/iOS

Turns an Android TV, Google TV or Fire TV into an **AirPlay screen-mirroring
receiver**. Macs, iPhones and iPads find the TV in their built-in **Screen
Mirroring** menu. You don't install anything on them and there's no code to
type in.

There's also an **iPad and iPhone app, Mango Cast**, that does the same on an
iPad: put your Mac's screen on it, or use it as a second display. See
[iPad and iPhone](#ipad-and-iphone).

- **Mac:** mirror the screen, or choose **Use As Separate Display** to use the
  TV as a second monitor. The TV offers 60 fps and the size picked under
  Settings → Mirroring → Resolution (720p, 1080p, 1440p or 4K), exactly as
  picked: by default 4K (3840 × 2160) with HEVC whenever its decoder takes
  it, so the Mac renders for the full panel instead of 1080p.
- **iPhone and iPad:** they fit their screen inside the size the TV offers,
  keeping its shape, so with 4K an upright iPhone sends about 1000 × 2160
  (998 × 2160 from a 15 Pro Max: every row a 4K TV has; a 1080p offer gets
  498 × 1080, 720p about 332 × 720) and an upright iPad 1620 × 2160.
  Sideways, an iPhone is wider than the TV, so each one is offered a display
  of its own shape as tall as the Resolution picked (2352 × 1080 at 1080p):
  it sends every row picked (2341 × 1080 from a 15 Pro Max) and Fill shows
  exactly 1920 × 1080 of them. At 4K that picture would be about 4682 ×
  2160, more than a 4K TV's decoder takes (HEVC level 5.1), so the offer is
  the widest the decoder takes and the phone sends as many rows as fit
  (about 4096 × 1890). An iPhone never sends more detail than its own screen
  has (1290 rows on a 15 Pro Max), and its screen stays on while it mirrors:
  iOS doesn't let an AirPlay receiver, Apple TV included, turn it off.
  The TV shows the whole picture in its own shape, never cropped (unless you
  pick Fill for a landscape iPhone) or squeezed. Above 1080p takes HEVC, which
  every iPhone from the 8 on and recent iPads send.
- **Sound** plays on the TV.
- **Apps:** the TV's home screen is laid out as Apple TV's (tvOS 26, its
  sizes read from Apple's own firmware): app icons six across with Apple's
  continuous corners, the first row on a dock of Liquid Glass, the focused
  icon larger and lit with its name under it. After News, Emulation and Asus
  ROG come the streaming apps, each icon with the service's logo: Netflix,
  YouTube, HBO Max, Paramount+, Peacock, Prime Video, Hulu, Disney+ and Tubi;
  then Mango's own pages as icons (What to Watch, Featured Free, Live TV,
  Sports, Search, Streaming Store, Settings), then the TV's other apps.
  **OK** on a tile opens the app. **Asus ROG** opens the Moonlight page: the
  gaming PC's games on clean black glass (a near-black tint the color behind
  glows through, a hairline edge, white words, one blue for what's chosen)
  over the picture of the game in focus, in a dark and a light theme. A thin
  side bar (Home, Library, Game Pass,
  Steam, and Settings at its foot); the game last played across the screen
  with the ones before it; every game as a cover; and the two stores' own
  lists, each a row. **OK** on a game starts it on the PC and streams it in
  Moonlight, and quitting it comes back to the page. **OK** on a store's
  game opens its card: one that's on the PC plays, and any other opens in
  the PC's own store, streamed, to install or buy with the controller. (The page is `tv-dashboard/`: a web page the app carries, and
  a sample of it is at /tv-dashboard/ on this repository's Pages.) One the TV
  doesn't have opens its page in Google Play (the Amazon Appstore on a Fire
  TV) to install it, and opens on the next press after that. **Holding OK**
  on a tile brings up its options in a panel like the gear's: Edit Home
  Screen first, as on Apple TV, then for an app Open and App info (the TV's
  own screen for the app: force stop, storage and cache, permissions), and
  last **Delete App**, on every tile. Mango asks as Apple TV asks ("Delete
  “YouTube”?"), then deletes the app from the TV with its data, through the
  TV's own shell: an app built into the TV too (YouTube, Netflix, Prime Video,
  Google Play), which Android TV's uninstaller can't remove, its updates
  first. For that Mango uses adb from the TV to itself, over Wireless
  debugging (`shell/TvShell.kt`), and pairs with the TV once, the first time:
  it turns Wireless debugging on, opens Developer options, and its
  accessibility service goes to Pair device with pairing code and reads the
  code itself (`shell/Pairing.kt`), then comes back Home and deletes the app.
  Until it has paired, an app the TV can uninstall goes through the TV's
  uninstaller. News, Mango's own pages like Sports, and a streaming app the
  TV doesn't have just come off Home. The Streaming Store's **Deleted from
  Home** row puts any of them back, at the end: an app built into the TV
  goes back on it from its own copy (`cmd package install-existing`), and
  an app installed again comes back by itself. While the
  Streaming Store tile is itself deleted, every tile's options have Put Back
  Deleted Apps. **Edit Home Screen**, or holding OK for 1.5 seconds, lifts the
  tile: it jiggles as Apple TV's do, the arrows move it anywhere on the grid,
  in or out of the dock's row (left and right stop at a row's ends, up and
  down go a row), the tiles it passes slide into its old place, and OK or
  Back sets it down. Home keeps that order; a newly installed app goes at the
  end. Every value (the 1.5 s hold, the jiggle, the 0.3 s moves) was read
  from tvOS 26.5's own Home screen with the REA skill. The app can also be
  set as the TV's Home app, so this screen is what **Home** brings up.
- **Settings and the gear:** the gear button, or Home's Settings tile, opens a
  panel at the right of
  whatever is on screen (the date and time, tiles for Picture, Sound, Inputs,
  Wi-Fi, Bluetooth and a sleep timer, the TV's notifications), and holding OK
  on a tile opens its options by the icon. Both are the same Liquid Glass as
  the dock: what's behind them frosted, saturated and left as bright as it is,
  under the dock's light tint and specular rim. The glass is as light as what
  it's over, so what's written on it takes its ink from that, as tvOS's glass
  does: white on dark glass, near black on light, on platters of lighter
  glass, the focused one white. The panel's **All settings** opens
  **Settings**, a whole page of that glass over the wallpaper,
  laid out as Apple TV's Settings is (its list's place and sizes read from
  tvOS 26's TVSettingKit with the REA skill): the page's name centred at the
  top, on the right capsule rows under their headers, and on the left a glyph
  for the row with the focus and what that row is for. Its first page has a
  row for each of the TV's own settings (Inputs, Picture, Sound, Network &
  Internet, Accounts & Profiles, Privacy, Apps, System, Accessibility, Remotes
  & Accessories, Help & Feedback); and **Mango Screen Cast**, the settings in
  the table below. Every row that opens something ends in the same glyph,
  Lucide's arrow-up-right. Some open another page of Settings on the glass:
  System, and under it About, Date & Time, Keyboard, Storage and
  Developer Options, which Mango shows and changes itself (the same settings
  the TV's own screens change; it needs the secure-settings permission
  granted over adb, and opens the TV's screens without it), and Restart. The
  rest open one of the TV's own screens: those
  are the TV maker's apps, and nothing of Mango's glass can
  be put behind them (their windows are opaque, and re-colouring another app
  takes root). So Mango draws them again: while one of the TV's own menus is
  in front (the TV's settings, Hisense's Picture, Sound and Inputs panels),
  the gear's accessibility service reads what's on it and Mango shows the
  same menu its own way over it, as a page of Settings or a panel of the
  glass, with the same rows, values, switches and sliders. The TV's own menu
  stays underneath with the focus, gets the remote's keys and does the work,
  so every setting still works; Mango's drawing only follows it. It comes
  down for a keyboard and for anything it can't read as a menu, and
  **Rebuilt TV menus** in Mango Screen Cast's settings turns it off. Every
  glyph is one of Lucide's.
- **Picture presets:** Hisense's Display & Picture, as Mango draws it, has
  two rows of Mango's own: **Picture Presets** at the top (the presets saved;
  choosing one sets every picture setting back to how it was saved) and
  **Save Preset** over Reset (a name, with the TV's keyboard, then Save).
  Hisense keeps the picture settings in its AV service, which only the TV's
  own apps and its shell may call, so Mango runs a small helper of its own
  (`picture/PictureHelper.kt`) in the TV's shell over its adb line to the TV,
  with Hisense's client library; it reads and sets picture mode, backlight,
  brightness, contrast, colour, tint, sharpness, colour temperature, local
  dimming, motion, noise reduction, gamma, white balance, the colour tuner
  and the rest.
- **Picture Lock** (Mango Screen Cast's settings, on unless turned off): the
  same helper stays running and holds every picture setting as it was last
  left; anything that moves one is undone within about five seconds. While a
  Hisense picture menu (or Picture Presets) is up it lets go, and what's set
  there is what it holds after. The first time it runs it turns off the TV's
  own automatic picture changes (Low Blue Light on Auto, Auto White Balance,
  the light sensor, Energy Saving, AI picture, Filmmaker detection, dynamic
  backlight and contrast).
- **Sharp screens:** the home screen and Settings are drawn at 1440p
  (2560 × 1440) whatever size the TV runs its menus at. Most 4K TVs run apps
  at 1920 × 1080 and stretch them 2× onto the panel; these two pages go to a
  2560 × 1440 surface instead, which the TV scales once. Their dialogs are
  drawn at the TV's own size.

## Requirements

| | |
|---|---|
| **TV** | Android TV / Google TV (Android 7 or newer), or Fire TV. |
| **4K** | A TV whose hardware HEVC decoder handles 4K at 60 fps. Most 4K Android TVs and streaming sticks have one, and so do many 1080p ones. A size picked under Resolution is always offered as picked; Diagnostics says when the decoder doesn't list it, and 1080p or 720p then plays on any TV. |
| **Sender** | Any Mac, iPhone or iPad with Screen Mirroring. Above 1080p needs one that sends HEVC (Apple silicon Macs, recent iPhones and iPads). |
| **Network** | The TV and the Apple device on the same network. For 4K, use Ethernet or 5 GHz / 6 GHz Wi-Fi. |

Samsung (Tizen), LG (webOS) and Roku TVs can't run Android apps. Many of them
already have AirPlay 2 built in.

## Install

**Download:** get `MangoScreenCast.apk` from the
[latest release](../../releases/latest) (or, before the first release, from
the `MangoScreenCast-apk` artifact of the latest
[Android TV app workflow](../../actions/workflows/android.yml) run). Then
sideload it from a computer on the same network with
[adb](https://developer.android.com/tools/adb) (turn on *Developer options →
Network debugging* on the TV first):

```sh
adb connect <tv-ip-address>
adb install -r MangoScreenCast.apk
# Lets the player open by itself when mirroring starts while another app is
# on screen (Google TV has no settings screen for this):
adb shell appops set com.mangoscreencast.tv SYSTEM_ALERT_WINDOW allow
# Lets the app install its own updates without asking:
adb shell appops set com.mangoscreencast.tv REQUEST_INSTALL_PACKAGES allow
```

Apps such as *Downloader* also work for the install itself; the two `appops`
lines need adb.

**Updates:** the app checks this repository's latest GitHub Release whenever
it comes to the front or a device stops mirroring, and every 10 minutes while
its home screen is up, and installs newer versions by itself while it's on
screen and nothing is mirroring (Settings → Updates: *Automatic*, *Ask first*
or *Off*). CI
publishes a release for every push to `main` or the development branch once
the `MANGO_KEYSTORE_BASE64` Actions secret holds the signing key (a base64'd
keystore; optional `MANGO_KEYSTORE_PASSWORD`, `MANGO_KEY_ALIAS` and
`MANGO_KEY_PASSWORD` default to `android`, `androiddebugkey`, `android`).
Every release must be signed with the same key as the copy on the TV, or
Android refuses the update.

**Build it yourself:**

```sh
git clone --recursive https://github.com/xgamer791/Mango-Screen-Cast
cd Mango-Screen-Cast/android-tv
./gradlew assembleRelease   # needs Android SDK 35, NDK 27.2, CMake 3.22
# -> app/build/outputs/apk/release/app-release.apk
```

## Use

1. Open **Mango Screen Cast For macOS/iOS** on the TV. It shows *Ready to Cast*,
   and the streaming apps along the bottom (**Left** and **Right** move along
   them, **OK** opens one).
2. On a **Mac**: Control Center → Screen Mirroring → your TV. To extend the
   desktop instead of mirroring it, choose **Use As Separate Display**. No
   code is needed. On macOS 26, Screen Mirroring can be removed from Control
   Center; add it back with Control Center → **Edit Controls**, or show it in
   the menu bar under System Settings → **Menu Bar**. Without it, use System
   Settings → Displays → **Add Display** and pick the TV.
3. On an **iPhone or iPad**: Control Center → Screen Mirroring → your TV.
   The screen is set in [Inter Display](https://rsms.me/inter/), standing in
   for Apple's SF Pro (SIL Open Font License; see
   `android-tv/third_party/inter-font/OFL.txt`), and its diagnostics in
   [Geist Mono](https://vercel.com/font) (`android-tv/third_party/geist-font/OFL.txt`).
   **Two names for one TV?** Hisense, Sony and some other Android TVs have
   Apple's AirPlay built in, listed under the TV's own name (*Master Bedroom
   TV*, say). That one mirrors at 1080p. Pick the app's name for the full
   picture; Settings → Diagnostics lists the other one whenever the TV sees
   it. To hide the TV's own entry, turn AirPlay off in the TV's settings
   (*Apple AirPlay and HomeKit*).
4. To stop: stop mirroring on the Apple device, or press **Back twice** on the
   TV remote. Press **OK** while mirroring to show live stats (resolution,
   fps, decode time).

**Settings** (on the TV's home screen):

| Setting | What it does |
|---|---|
| TV name | The name Apple devices show. *Mango Screen Cast For macOS/iOS* unless you change it. |
| Resolution (under Mirroring) | *4K* (3840 × 2160, default), *1440p* (2560 × 1440), *1080p* (1920 × 1080) or *720p* (1280 × 720): the size every Mac, iPhone and iPad casts to the TV at. What you pick is what the TV offers them, exactly as picked: nothing resets it or lowers it. Picking a new one restarts the TV's AirPlay server, which stops any mirroring; start it again on the device. Above 1080p goes out as HEVC, 1080p and 720p as HEVC or H.264, whichever the device sends. Apple devices scale their screen to fit inside it, keeping its shape, never stretched: at 4K an upright iPhone 15 Pro Max sends 998 × 2160, every row a 4K TV can show. An iPhone is offered its own shape as tall as the pick, so held sideways it sends every row picked (2341 × 1080 at 1080p, 3122 × 1440 at 1440p) and *Fill* shows exactly the picked size of them; at 4K it gets the widest picture the TV's decoder takes instead (about 4096 × 1890; all 2160 rows would be 4682 wide), where a 16:9 offer got 3840 × 1772. *Show stats* says how much of the picture is on screen. On a Mac, leave the TV's display at its default in System Settings → Displays, which follows what the TV offers. |
| Frame rate | The most frames per second Apple devices may send: *120 fps* (default), *60 fps* or *30 fps*, offered exactly as picked, whatever the TV's screen or decoder tables report. A TV with a 120 Hz mode is switched to it for a 120 fps stream; a screen Android reports at 60 Hz shows 60 of them, and the setting says so. Apple devices treat this as an upper limit and may still send 60; *Show stats* shows what arrives. |
| Frame pacing | *Balanced* (default) shows each frame right away, one per screen refresh. *Fastest* shows frames the moment they're decoded. *Smoothest* holds one frame back to absorb Wi-Fi jitter. |
| iPhone in landscape | *Fill the screen* (default), *Fit whole picture* or *Stretch to the screen*. iPhones are wider than a TV, so the whole picture leaves black bars above and below; Fill zooms in to cover the TV and cuts off the left and right edges (a 16:9 video then fills the TV exactly); Stretch pulls the picture out to the whole screen, nothing cut off and no bars, but everything a little taller. Mac screens and portrait phones are never cropped or stretched. While mirroring, press **Up** (Fit → Fill → Stretch) or **Down** to switch. |
| Sound | Play the device's audio on the TV. |
| Show stats | Overlay while mirroring: resolution (and how much of it Fill shows), codec, fps, the bitrate the sender is using, decode time, and the size this device was offered. |
| Diagnostics | What the TV detected (panel, decoders), what it offers Apple devices, and the recent AirPlay and decoder log. Include this when reporting a problem. |
| Stay visible after closing the app | Keeps the TV in Screen Mirroring lists while you use other apps, and after the TV restarts. For mirroring to bring the player up by itself, Android also needs *Display over other apps* for the app; on Google TV grant it with the `SYSTEM_ALERT_WINDOW` adb line above. Diagnostics shows whether it's granted. |
| Updates | *Automatic* (default) installs new releases as soon as nothing is mirroring: the app looks whenever it comes up or mirroring ends, and every 10 minutes while the home screen is up. *Ask first* shows an Update button on the home screen. |

## iPad and iPhone

**Mango Cast**, the app in `ios/`, makes an iPad (or iPhone) an AirPlay
receiver, with the same AirPlay core as the TV app. Your Mac finds it in Screen
Mirroring as *Mango Cast iPad*, and mirrors to it or uses it as a second display
with **Use As Separate Display**. Sound plays on the iPad.

**Sideways only.** Mango Cast always runs in landscape, whichever way the iPad
is held, and takes the whole screen (no Split View).

**Resolution fills the screen.** The iPad offers exactly its own screen
sideways: its native pixel count (for example 2160 × 1620 on a 10.2-inch iPad,
2360 × 1640 on an iPad Air, 2752 × 2064 on a 13-inch iPad Pro), with HEVC. So a
separate display fills the screen edge to edge at full sharpness. Macs that
can't send HEVC (Intel Macs) get the same shape at about 1080p.

To find a sweet spot, Settings → **Resolution** lists sizes above **Native**,
every 5% up to the largest HEVC allows at 4K's height (2880 × 2160, 133%, on a
10.2-inch iPad; 3108 × 2160 on an iPad Air), which give a separate display
more room (everything smaller) and are shrunk to fit the iPad; then
**Native**; then smaller sizes, every 5% from 95% down to 40% (and 66%),
smoother over busy Wi-Fi and bigger text on a separate display. **Every size
listed has the iPad's exact shape**, so
whatever size you pick, the picture still fills the screen. That's the size
the iPad tells the Mac (or iPhone, or any other AirPlay sender) to send. On the
Mac, leave the AirPlay display's resolution in System Settings → Displays at
its default, which follows what the iPad offers.

**Backing out.** A new size is only tried at first, the way a Mac treats a
display change:

- The next time you mirror, Mango Cast asks **Keep 1888 × 1312?** with a
  20-second countdown. Tap **Keep**, or **Go back**.
- It goes back to the last size that worked by itself if you don't answer, if
  no picture arrives within 15 seconds, if the picture keeps failing, if
  mirroring stops before you keep it, or if the app closes mid-try.
- While a size is being tried, the home screen says so with a **Go back**
  button, and Settings has one too.
- Whenever you're not at the size the iPad starts with, the home screen has
  **Back to the default resolution**, which is always safe.

A *mirrored* Mac keeps its own shape (a MacBook is wider than an iPad), so it
shows with thin bars; tap **Fill** (or double-tap) to zoom it to cover the
screen instead.

It needs iPadOS or iOS 16 or newer, and the Mac and the iPad on the same
Wi-Fi network.

### Install

Mango Cast comes through **TestFlight**. Every push to `main` or the
development branch builds a new version (1.0.*n*) and uploads it to App Store
Connect. Once Apple has processed it, usually within half an hour, it shows up
in the **TestFlight** app on the iPad. TestFlight installs it, by itself with
automatic updates on, or with a tap. Settings → **Updates** in Mango Cast shows
the version you have.

**Setting up the uploads (once).** CI signs and uploads with an App Store
Connect API key, which needs a paid Apple Developer account:

1. In [App Store Connect](https://appstoreconnect.apple.com), the app's record
   must exist (Apps → **+** → New App) with the bundle ID
   `com.mangoscreencast.ios`. If the app's record uses another bundle ID, set
   it as the `IOS_BUNDLE_ID` Actions variable (repository Settings → Secrets
   and variables → Actions → Variables).
2. Users and Access → Integrations → **App Store Connect API** → Team Keys:
   generate a key with the **Admin** role (Apple only lets Admin keys create
   the signing certificate and profile). Download the `.p8` file; Apple only
   offers it once.
3. Add these repository secrets (Settings → Secrets and variables → Actions):

   | Secret | Value |
   | --- | --- |
   | `APP_STORE_CONNECT_KEY_ID` | The key's Key ID. |
   | `APP_STORE_CONNECT_ISSUER_ID` | The Issuer ID shown above the keys. |
   | `APP_STORE_CONNECT_KEY` | The whole contents of the `.p8` file. |
   | `APPLE_TEAM_ID` | Your Team ID (developer.apple.com → Account → Membership details). |

4. Run the **iOS app** workflow (Actions → iOS app → Run workflow), or push.

### Use

1. Open **Mango Cast** on the iPad. The first time, allow **Local Network**
   access. Without it your Mac can't see the iPad.
2. On the Mac: Control Center → **Screen Mirroring** → *Mango Cast iPad*. To
   use the iPad as a second display instead of a copy, choose **Use As
   Separate Display**. Without Screen Mirroring in Control Center, use System
   Settings → Displays → **Add Display**.
3. Tap the iPad's screen while mirroring to show who's mirroring, **Fill** /
   **Fit**, a **Stop** button and live stats. Double-tap to switch Fill / Fit.
   Pinch to zoom in. To tap, scroll and type on the Mac instead, see
   [Control the Mac from the iPad](#control-the-mac-from-the-ipad).

**Leaving the app doesn't disconnect.** Switch to another app or lock the iPad
and your Mac stays connected, and the iPad stays in Screen Mirroring lists;
only closing Mango Cast (swiping it away in the app switcher) disconnects it.
iOS suspends apps in the background unless they play sound, so Mango Cast
keeps its audio output running, silently when there's nothing to play and
mixed with other apps' sound. iOS doesn't let apps decode video in the
background either, so leaving while the Mac mirrors shows its screen in
**Picture in Picture**, and the picture is live the moment you come back.
Close the floating window and the connection still stays; the picture
catches up when you return (or, after a long time away, at the Mac's next
full frame). A phone call or Siri can still pause the app; if that happens,
Mango Cast restarts AirPlay when you come back.

**Settings** (gear button on the home screen):

| Setting | What it does |
|---|---|
| Name | What your Mac shows in Screen Mirroring. *Mango Cast iPad* unless you change it. |
| Resolution | Larger than Native (up to 4K's height), Native (the screen's own pixels), or 95% down to 40% of it, all in the iPad's exact shape, sideways. New sizes are tried first and go back by themselves unless kept (see above). |
| Fill the screen | Zoom a mirrored picture of another shape to cover the screen, cutting off its edges. Same as Fill / Fit while mirroring. |
| Sound | Play the Mac's audio on the iPad. |
| Keep running in the background | On by default: leaving the app or locking the screen keeps the Mac connected (see above). Off, Mango Cast stops receiving when you leave it. |
| Picture in Picture when you leave | On by default: leaving while a Mac mirrors shows its screen in a floating window. |
| Show stats while mirroring | Resolution, codec, frame rate and bitrate in a corner. |
| Keep the screen on while waiting | On by default. It always stays on while mirroring. |
| Updates | The version you have. New versions come through TestFlight. |
| Mac control | Link with a Mac running Mango Cast Remote (once), unlink Macs, and turn controlling on or off. |
| Diagnostics | What the iPad offers and the recent AirPlay log, with a Share button. |

### Control the Mac from the iPad

AirPlay only carries the picture and sound, one way. To work on the Mac from
the iPad, run **Mango Cast Remote** on the Mac: a small menu bar app that plays
the iPad's taps and typing there. The controls are the same as Holli Bot's
Screen on iOS. There's no trackpad on the picture; the picture is the Mac's
screen:

| On the iPad | On the Mac |
|---|---|
| Tap | Clicks there. Two quick taps double-click, three triple-click. |
| Swipe with one finger | Scrolls where the finger is, up and down or sideways (whichever way it went most). The page follows the finger, and a quick swipe carries on and slows down. |
| Pinch | Zooms the iPad's picture, up to 6×, about the fingers (nothing happens on the Mac). Zoomed in, a finger moves the picture around and a tap still clicks exactly what's under it. The zoom button (**2.5×**, say) shows the whole screen again. |
| Keyboard button | The iPad's keyboard types on the Mac as you type: suggestions, dictation, emoji and other languages included. Return, Backspace and, on a keyboard attached to the iPad, Tab, Esc, the arrows, F1–F12 and shortcuts like ⌘C, ⌘Tab or ⌃C are pressed on the Mac. ⌘V pastes what the iPad copied, as typing. |
| Mouse or trackpad attached to the iPad | The pointer follows it; click, right-click (two-finger click), drag and scroll. |

**Set it up once:**

1. Download `MangoCastRemote-mac.zip` from the
   [`ios-latest` pre-release](../../releases/tag/ios-latest), which CI updates
   with every build (it can't go through TestFlight: App Store apps can't be
   allowed to click and type on the Mac). The iPad can AirDrop you the link
   (Settings → **Link with a Mac**). Open the zip and move
   **MangoCastRemote** to Applications. (Or build the **MangoCastRemote**
   scheme in Xcode.) It's signed ad hoc, not by Apple, so the first time,
   Control-click it → **Open**, or allow it under System Settings → Privacy &
   Security → **Open Anyway**.
2. The first time it runs, it asks to be allowed under Privacy & Security →
   **Accessibility** (macOS only lets apps it lists there click and type),
   and adds itself to your login items, so it's always there after that. It
   lives in the menu bar (a pointer icon).
3. On the iPad, tap **Link** (on the mirrored picture, or Settings → **Link
   with a Mac**). A code pops up on the Mac; enter it on the iPad.

That's it: they stay linked until you unlink them (Settings → Unlink on the
iPad, or **Unlink all iPads** in the Mac's menu), even if Mango Cast is
deleted and installed again: the link is kept in the iPad's keychain, which
iOS keeps. From
then on, while that Mac mirrors to the iPad, the iPad connects to it by
itself and the **Controlling** button shows at the top. Tap it to turn
controlling off (taps then show the controls again, as without it).

Everything goes over your Wi-Fi only, encrypted (TLS with a key only linked
devices hold). The code only works while the Mac shows it, for five minutes,
and it's what keeps another device on the network from linking itself.

**After updating Mango Cast Remote**, macOS may see it as a new app: if taps
stop working and the iPad says to allow it under Accessibility, remove
Mango Cast Remote from the Accessibility list with **−** and allow it again.

**Sidecar:** if your Mac and iPad are signed in to the same Apple ID and both
support it, macOS's built-in Sidecar also puts the Mac's screen on the iPad
(it shows up in the same Screen Mirroring menu), with touch and Apple Pencil
input. Mango Cast works across Apple IDs, on iPads that Sidecar doesn't
support, and from iPhones and other iPads too.

## What makes it fast

The app removes as much delay as the TV side can:

- **The network is never kept waiting.** Each frame is handed off to a
  decoder thread the moment it arrives. Apple devices lower their bitrate
  when a receiver reads slowly, so this keeps the picture at full quality.
- **Hardware decoding** straight onto a video overlay surface, with each chip
  vendor's low-latency decoder modes switched on (Android 11 low-latency,
  Qualcomm, MediaTek, Realtek, HiSilicon).
- **Game mode.** The player asks the TV for ALLM / minimal post-processing.
  TV picture processing can otherwise add a lot of delay.
- **120 Hz output.** For a 120 fps stream the player switches the TV to its
  120 Hz mode at the screen's full size, when it has one; never to a smaller
  size for the sake of the rate. At 60 fps, if the TV is set to 50 Hz or
  24 Hz, it switches to a 60 Hz native-resolution mode so frames play evenly.
- **Frame pacing** that never shows two frames in one refresh, without adding
  a buffer by default. A short burst of frames Wi-Fi held back is spread
  over the refreshes that follow; past a couple of refreshes a frame goes
  instead, so the picture stays current. A stream faster than the screen
  (120 fps on a 60 Hz TV) gets one frame per refresh, the rest skipped
  before they reach the screen, so the decoder never backs up.
- A **low-latency Wi-Fi lock** while mirroring, so the TV's Wi-Fi doesn't drop
  into power save.
- **No restart on screen changes.** If the player goes to the background, the
  decoder keeps running off-screen, so the picture comes back instantly
  without waiting for a keyframe.
- **Clean starts.** The decoder always starts on a keyframe and is sized from
  the stream itself, so rotating an iPhone or changing the Mac's resolution
  doesn't leave a blocky picture.

## Limitations

- **AirPlay's own latency.** Apple devices encode and buffer the stream
  before sending it, and a receiver can't change that. This app keeps the
  TV's share of the delay as small as it can, but AirPlay is not a
  gaming-grade link.
- **Not yet tested on real TVs and Apple devices.** It builds, its unit tests
  pass, and CI checks what the AirPlay server advertises. Please report what
  you see on your hardware.
- **Music-only AirPlay** (sending just audio from Apple Music) uses Apple
  Lossless, which this app doesn't decode yet. Mirroring audio works.
- **AirPlay "video" mode** (an app handing the TV a video link) isn't offered,
  so apps fall back to mirroring the screen.
- Only one device mirrors at a time. A new one takes over the screen.
- **iPad app:** it keeps receiving in the background by keeping its audio
  output running, so anything that takes the audio away for good (a long
  phone call) can still pause it until you come back. CI builds it, and its
  tests decode real H.264 and HEVC frames in the simulator.

## How it works

```
android-tv/
  app/src/main/cpp/        JNI bridge, server start-up, dns_sd → NsdManager shim
  app/src/main/java/...    Kotlin app
    airplay/               AirPlayReceiver (server lifecycle, status), ServiceAdvertiser
    media/                 VideoDecoder (MediaCodec + pacing), AudioPlayer, NAL parsing
    display/               works out the resolution and codecs to offer
    apps/                  the home screen's streaming apps: which are installed, opening them
    ui/                    Home, Mirror (player), Settings
  third_party/uxplay       AirPlay protocol (git submodule)
  third_party/libplist     Apple property lists (git submodule)
  native-test/             host build of the AirPlay core + checks of what it advertises
ios/
  MangoScreenCast.xcodeproj   generated by tools/gen_ios_project.py
  MangoCore/               C bridge to the same AirPlay core (built from android-tv/)
  MangoScreenCast/         SwiftUI app
    AirPlay/               Receiver (server lifecycle, status), Bonjour advertising
    Media/                 VideoRenderer (VideoToolbox), AudioPlayer, NAL parsing
    Views/                 Home, Mirror (player), Settings
  MangoScreenCastTests/    unit tests, including decoding real H.264/HEVC frames
  MangoScreenCastUITests/  screenshots of each screen, for checking layouts
```

On the iPad the same UxPlay core is built with Xcode against
[OpenSSL-Package](https://github.com/krzyzanowskim/OpenSSL-Package) (a
prebuilt OpenSSL for Apple platforms). Video goes to an
`AVSampleBufferDisplayLayer`, which decodes it in hardware and shows each frame
as soon as it's ready. The frames since the last keyframe are kept, so if iOS
interrupts the decoder the picture comes back at once. Audio is decoded with
Core Audio's AAC-ELD decoder. Service records are published with Bonjour
(`NetService`).

After adding or removing a source file, run `python3 tools/gen_ios_project.py`
and commit the regenerated project.

The AirPlay protocol comes from [UxPlay](https://github.com/FDH2/UxPlay), an
actively maintained open-source AirPlay mirroring server. It handles pairing,
FairPlay, decryption and the RTP streams. It's built for Android with the NDK
against Google's prebuilt OpenSSL. Its desktop renderers (GStreamer) are left
out: decoded video and audio go to Android's MediaCodec instead.

The service records that make the TV show up in Screen Mirroring are built by
UxPlay and published through Android's NsdManager. The TV offers
`width × height @ 120 fps` (or 60) from its panel and decoders, and adds HEVC
when it can decode it. That's what lets Apple devices send more than 1080p.

**Tests:** `./gradlew testDebugUnitTest` runs the Kotlin unit tests.
`android-tv/native-test` builds the AirPlay core on Linux. It checks the
service records and the `/info` reply Apple devices read (display size,
60 fps, HEVC flag, no password). CI runs both and builds the APKs. For the
iPad app, CI runs its tests on an iPad simulator, uploads the build to
TestFlight, and takes screenshots of the home and Settings screens on every iPad simulator (and
an iPhone), sideways (the `ios-screenshots` artifact).

## License

The app links UxPlay, which is GPL-3.0, so if you distribute the app it must
be under GPL-3.0. libplist is LGPL-2.1. OpenSSL 1.1.1 is under the OpenSSL
license. AirPlay is a trademark of Apple Inc. This project isn't affiliated
with Apple. The home screen's step icons are [Lucide](https://lucide.dev)'s
(ISC; see `android-tv/third_party/lucide/LICENSE`). The streaming apps' names and logos (Netflix, YouTube, HBO Max,
Paramount+, Peacock, Prime Video, Hulu, Disney+, Tubi) are trademarks of
their owners, shown only to name and open their apps; this project isn't
affiliated with them either. The logo files come from each service's
official artwork as published on Wikimedia Commons.

## Web mock

The repository root also holds a web mock of the TV's first "Ready to Cast" screen.

`index.html` is the "Ready to Cast" home screen, authored at 2560×1440 (1440p) and scaled to fit
whatever window it opens in (`app.js`). Open the file in a browser, or serve the folder:

```sh
python3 -m http.server 8080
# http://localhost:8080
```

- `styles.css` holds every coordinate, measured from the reference mock and scaled to 1440p.
- The wallpaper layer (`.wallpaper`) is blank on purpose.
- The center strip's frosted layer is `.glass__base`; its tint is the `--glass-base` custom property.
- Brand marks live in `assets/logos/`.
