# Sift

Sift is a fast photo and video browser for Android tablets, phones, and
Chromebooks. It browses folders on the device and on SMB network shares, shows
a grid of thumbnails almost at once, and opens photos full screen.

Download the APK from [Releases](https://github.com/sbekti/sift/releases), or
build it from source (see [Build](#build)).

Releases are signed with the Sift key. Before installing one, check that its
signing certificate has this SHA-256 fingerprint, and do not install it if the
fingerprint differs:

```sh
apksigner verify --print-certs sift-1.0.0.apk
```

SHA-256: `ae:43:8b:58:a2:c3:30:63:60:38:6d:99:ed:80:a3:5b:df:b6:f0:48:24:8d:40:2e:73:52:2b:de:0e:29:e0:f7`

To check that an APK was built from this repository by its release workflow,
run `gh attestation verify sift-1.0.0.apk -R sbekti/sift`.

## What it does

- Browses the device's storage and SMB network shares, including shares that
  need a domain login.
- Shows the small preview stored in each photo first, then a sharper thumbnail
  for large tiles, so a folder of thousands of photos fills the screen at once.
- While the grid rests on a network folder, loads the rest of its previews in
  the background, nearest first, on unmetered networks only.
- Keeps thumbnails and photos in a cache on the device, 1 GB by default. It
  never writes anything to the server and never changes, moves, or deletes
  files.
- Shows the photos of a folder and all folders under it with Include
  subfolders in the View menu.
- Sorts by name, date taken, date modified, size, or type, either way. Dates
  taken of network photos are read once and kept on the device.
- Keeps bookmarked folders in the sidebar.
- Opens photos full screen with pinch and double-tap zoom, plays videos, and
  runs a slideshow.
- Works from a keyboard: Space opens the selected photo and closes it again.

## Keyboard shortcuts

In the grid:

| Shortcut | Action |
|---|---|
| Arrows | Move between folders and photos |
| Enter, Space | Open the selected folder or photo |
| Backspace | Go to the parent folder |
| +, - | Larger, smaller thumbnails |

In the viewer:

| Shortcut | Action |
|---|---|
| Left, Right, Page Up, Page Down | Previous photo, next photo |
| Space, Escape | Close the viewer and return to the photo in the grid |
| +, -, 0 | Zoom in, zoom out, fit the photo |
| F | Hide or show the bars |
| K | Play or pause a video |
| S | Start or stop the slideshow |

## Gestures

- Pinch the grid to change the thumbnail size.
- Swipe right across the grid to go back to the folder before, and left to go
  forward again, as in a browser.
- Drag the handle that appears on the right edge while scrolling to move
  through a folder fast; a label shows where you are, and in a date sort the
  years show along the edge.
- In the viewer, swipe sideways to move between photos, drag down to close, and
  swipe up for the details. Pinch photos and videos to zoom; double-tap steps
  through fit, fill the screen, and 100%. While zoomed in, a swipe pans the
  picture; keep swiping past its edge to move to the next one. Tap to hide or
  show the bars and video controls; zooming in hides them until the picture is
  back at fit.

## Network shares

Add a share in Settings > Network shares. It needs the server and the share
name, and may have a start folder, a domain, and a user. The user can also be
written as `DOMAIN\user`. Test connection checks the details before you save.

Sift connects over SMB 2 and 3 and encrypts the connection whenever the
server can. With Require encryption on, it refuses servers that can't. The
password is encrypted with a key kept in Android Keystore.

## Build

You need a Linux machine with Docker. The image in `Dockerfile` pins the JDK
and the Android SDK, so the machine needs nothing else. To install on a device
you also need `adb` from Android platform-tools. Sift runs on Android 12 or
later.

```sh
scripts/build-apk              # release APK, unit tests, formatting check, and lint
scripts/build-apk debug        # debug APK and unit tests
scripts/deploy                 # release build, install on a device, and open
```

Builds are signed with a key in `${XDG_DATA_HOME:-~/.local/share}/sift`.
`CREATE_SIGNING_KEY=1` creates one on the first build. Debug and release builds
share one application ID (`com.bekti.sift`), so a device only ever has one
Sift. Keep the key: Android only installs an update signed with the same key.

CI builds the release APK with a throwaway key on every push to `main` and
every pull request, and keeps it as a build artifact. Pushing a tag such as
`v1.0.0` that matches `versionName` publishes a release signed with the Sift
key. CI reads the key from the `SIGNING_KEY` (the base64 `signing.p12`) and
`SIGNING_PASSWORD` secrets of the `release` environment, which only `v*` tags
can use. It checks the APK's certificate against the fingerprint above and
attests where the APK was built. Releases are immutable: raise `versionName`
and `versionCode` to fix one.

## Tests

Unit tests run with every build. They cover sorting, folder listings and
subfolder scans, SMB errors and user names, thumbnail cache keys, photo
details, block reads for network video, the slideshow order, and double-tap
zoom steps. Browsing, thumbnails, gestures, and playback are tested by hand on a
device against local storage and an SMB share.

## Acknowledgments

Sift uses [smbj](https://github.com/hierynomus/smbj) for SMB,
[Coil](https://github.com/coil-kt/coil) for images,
[Telephoto](https://github.com/saket/telephoto) for zooming,
[Media3](https://github.com/androidx/media) for video, and
[Material Symbols](https://fonts.google.com/icons) for icons.

## License

GPL-3.0. See `LICENSE`.
