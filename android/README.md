# Aeri for Android

The native Android target uses the desktop application's Rust entry point, egui
interface, playback engine, YouTube Music backend, themes and translations.
The player runs locally on the phone and follows Android's screen orientation.
In portrait, the bottom tabs open Home, Explore, Library, Listen Together and
Settings. Tap a song's artwork or title on the mini player to expand it. Drag
the timeline to seek. The expanded player has playback modes, lyrics, queue,
speed and song actions. Its upper menu includes related songs and comments.
Android Back steps out of the current view and backgrounds the app at the root.
Enable Auto-rotate to return to the desktop layout and zoom in landscape.

### Touch controls

On narrow displays a playlist or album shows the artwork above its title.
Swipe up over a song to scroll. Tap a row to play or tap the menu at the
right for song actions. When the current playlist or queue permits sorting by
hand, drag the three lines on the left. To reorder your own playlist, wait
for loading to finish and use the custom order with search and selection off.
On a phone, Home's square cards fit two across and their shelves move with a
horizontal swipe; the desktop arrow controls are hidden to leave room for titles.
The Android build enables Rust compiler optimizations for the application,
egui rendering, audio playback and the AAC, MP3 and FLAC decoders.

## Installation

Install the ARM64 APK on a 64-bit ARM phone running Android 8.0 or newer with
OpenGL ES 3.0. Android may ask you to allow installation from the browser or file
manager. Keep Play Protect enabled. This build uses a development signing key.

The package ID is app.aerimusic.android. Upgrades retain app data
when signed with the same key.

## Building the native APK

Use Linux x86-64, curl, unzip, sha256sum, a JDK (17 or newer), Rust stable, Android SDK Platform 35,
Build Tools 35.0.0, NDK r27c, host libclang, GCC, Perl, Make, zip and binutils.
Set ANDROID_HOME and ANDROID_NDK_HOME to the SDK and NDK roots. Set
LIBCLANG_PATH to your host libclang library if bindgen cannot find it.
From the checkout run

    rustup target add aarch64-linux-android
    cd android/native
    ./build.sh aarch64

For an emulator use the x86_64-linux-android Rust target and ./build.sh x86_64.
Passing both architectures builds a universal APK. Use a checkout that preserves
the assets, locales and vendor symlinks. The build outputs
android/build/native/Aeri-Native.apk and generates android/build/debug.jks
if absent. This is a development signature. Keep the key private for upgrades.
The first build downloads AndroidX WebKit for asynchronous WebView startup,
Core for runtime support and Annotation for compilation. `webview-deps.sh`
checks the SHA-256 of each Google Maven artifact, including cached copies.
The native build has its own Cargo manifest and lockfile, leaving the
desktop dependency set intact.

## Checking Android sign-in

Run these commands from `android/native` with a JDK and SDK Platform 35.
They work before building the app and use synthetic data.

    platform="$ANDROID_HOME/platforms/android-35/android.jar"
    mkdir -p ../build/checks
    javac -encoding UTF-8 -cp "$platform" -d ../build/checks \
        AndroidVault.java WebOrigins.java checks/StorageAndNavigation.java
    java -cp "../build/checks:$platform" app.aerimusic.android.StorageAndNavigation

The JVM checks cover encryption round trips with a temporary key, record binding,
allowed and rejected destinations, hostname display and session cookie selection.
To compile the Android activity and resources as well, run `./package.sh java`
with the build environment above. Neither check runs WebView or Android Keystore.

### What happens after verification

Starting WebView on the player's UI thread could leave the phone unresponsive
before the form appeared. `AeriActivity` now launches a non-exported
`WebActivity` in the app's `:web` process. It has its own UI thread and shares
the app's UID. The window has a five-minute limit. Closing it cancels the request.

`WebOrigins` checks top-level navigation against exact HTTPS hosts for each
operation. Google can redirect after two-step verification when YouTube already
has a session. Previously a blocked redirect could show an error until the user
tapped **Try again**. The destination stays blocked. Both the normal return
and this fallback read cookies only for `https://music.youtube.com/`. A nonempty
`SAPISID` or `__Secure-1PAPISID` lets the app submit a candidate to
`session_from_cookie` in `src/ytmapi.rs`. The backend checks the session with
YouTube before reporting success. If no candidate exists on a blocked redirect,
the window shows a warning and the hostname when available.

`AndroidVault` uses AES-256-GCM with an Android Keystore key and binds each
record to its file name. At startup, `src/vault.rs` migrates legacy records
and marks completion only after processing the directory. An interrupted
migration can resume on the next launch. The manifest and extraction rules
exclude app data from backups and device transfers.

### On a phone

1. Start signed out. Open Google sign-in, close it before entering anything,
   and reopen it. Check that the player stays responsive.
2. Complete the account's required verification. Confirm that the window closes
   without a retry and the correct library loads. Restart and check the account.
3. Sign out, restart and confirm that the previous account stays signed out.
4. To check migration, install over a signed-in older preview with the same
   signing key. Restart twice and check the library. A clean install cannot
   exercise migration.

For a network error, record the operation name, timing and whether it repeats.
Omit account details, URLs and cookie values. Follow [the security policy](../SECURITY.md)
for suspected vulnerabilities.

## Platform differences

- Aeri uses Android media controls, audio focus and a foreground playback
  service. The UI fits one content column in portrait and uses the desktop
  layout in landscape.
- Android system WebView is used for interactive account sign-in and lyrics
  verification. Streaming uses the Rust player. Google may decline embedded
  sign-in. WebView runs in a private process and clears browsing data on entry
  and exit. Android Keystore protects saved session records. On upgrade the app
  migrates existing vault records before opening accounts. Android backups are disabled.
- Imports use the system document picker. Exports and downloads use the app's
  external Documents and Music directories. Back up files before uninstalling.
- Desktop tray, global shortcuts, separate floating windows, computer audio
  loopback, desktop auto-update and external helper programs such as Node,
  yt-dlp and the Sing worker are unavailable. Android omits the desktop mini player, app icon,
  Discord and global shortcut categories, window and renderer settings,
  desktop updates, desktop audio device selectors and loopback recognition.
  Some desktop-specific choices can still appear in shared menus. External
  service features depend on the provider, account and network.


## Touch regression tests

Run `cargo test --manifest-path android/touch-tests/Cargo.toml` on a desktop.
The tests use the Android input adapter and a headless egui playlist fixture.
They exercise taps, batched and continuous swipes, drag handles, screen rotation
and a long Spanish heading at several widths. The fixture does not test the
Android window manager, graphics driver, audio or online services.

## Phone controls

In Settings, swipe vertically over a horizontal slider to scroll. Drag
sideways to change its value. On Android 12 and later, select System as
the accent color to use the device palette. The playback notification
includes previous, play/pause and next actions on Android 8–12.

To check a build on a phone, start a long playlist, scroll over a song and
reverse direction before lifting your finger. Open Settings and repeat on
a slider, then try a horizontal adjustment. Interrupt a swipe by opening
the notification shade and check that the next swipe still scrolls. With
a song playing, try the media controls from the lock screen.
