# Build Report — Saitube V1.0

**App name: Saitube** (user-given name; the working name during the first
hours of the build was "Video Downloader" — renamed everywhere user-visible
before delivery). Package (technical, invisible to users):
`com.videodownloader.app`. Launcher label verified with aapt2 badging:
`application-label:'Saitube'`.

Fresh project, built from scratch in `~/workspace/snap-downloader/` — no
files, R classes or verification artifacts were copied from any previous
project. Verification ran in the fresh dir
`~/workspace/snap-downloader-verify-v1/` with R generated from THIS
project's own resources.

## Dependencies — versions and how each was verified

| Dependency | Version | Verified how |
|---|---|---|
| NewPipeExtractor | **v0.27.1** | JitPack builds API (`jitpack.io/api/builds/com.github.TeamNewPipe/NewPipeExtractor`) lists v0.27.1 status `ok`; GitHub releases show v0.27.1 (2026-11-10) as the latest stable. The real jar (818,424 bytes) was downloaded from JitPack and every API used was checked with `javap` against it (NewPipe.init, Downloader.execute/Request/Response, SearchInfo.getInfo, KioskInfo.getInfo, StreamInfo getters, PlaylistInfo.getInfo/getMoreItems, VideoStream/AudioStream/SubtitlesStream fields, YoutubeSearchQueryHandlerFactory constants). Its POM declares nanojson, jsoup 1.24.1, jsr305, protobuf-javalite, rhino — pulled transitively by Gradle. |
| OkHttp | 4.12.0 | Jar fetched from Maven Central into the verify dir; the extractor is downloader-agnostic (its POM does not pin OkHttp), and 4.12.0 is the current stable the NewPipe app itself pairs with the extractor. Our `OkHttpDownloader` implements the extractor's `Downloader` interface over it. |
| Media3 (ExoPlayer, UI, session, DASH) | 1.4.1 | AARs fetched from Google Maven (maven.google.com) into the verify dir; classes.jar extracted from each AAR for the compile check. |
| AndroidX Core | 1.13.1 | AAR from Google Maven (FileProvider for sharing local files). |
| Gradle / AGP / Kotlin | 8.7 / 8.5.2 / 2.0.20 | Genuine `gradlew` (8,714 bytes) and `gradle-wrapper.jar` (43,453 bytes) fetched from the official gradle/gradle GitHub tag v8.7.0 — both included at the project root. |

## Shell / design (matched to the reference home screenshot)

- Faded pastel **collage background** behind the hero: a custom
  `CollageView` draws soft pastel rounded tiles with simple original glyphs
  (play triangle, camera, chat bubble, music note, "f", "X") scattered
  diagonally, rotated slightly, at low opacity.
- **Top text tabs:** Search | YouTube | Music | More — selected tab is bold
  black with a thick **yellow (#FFC926) underline**.
- **Wordmark:** "Saitube", big bold rounded, in the signature yellow,
  centred over the hero.
- **Giant rounded search pill:** white, thin grey border, download-arrow
  icon on the left, "Search to download" placeholder, solid **yellow
  circle button with a black magnifier** on the right.
- **Bottom bar (3 items):** Download (magnifier) / Play (play-in-screen) /
  Settings (gear), line icons + labels, selected = black/bold.
- **Tab mapping:** Search tab = hero home (search pill, paste-link card,
  site tiles, trending); YouTube tab = trending + YouTube search; Music
  tab = YouTube Music / SoundCloud search + playlist shortcuts; More tab =
  tools grid (Browser, Downloads Manager, WhatsApp Status Saver, Vault,
  Playlist Download, Night Mode, Console). Bottom Play = Library; bottom
  Settings = Settings. Notification tap opens the Downloads manager.

## Iconography (matched to the reference vector style)

- All icons are **hand-drawn flat vector drawables** in one consistent
  language (thin single-colour strokes / simple fills) — 51 drawables, no
  raster images, no emojis, no stock Material icon set.
- **Site tiles:** soft pastel rounded squares, each with the site's simple
  brand glyph drawn as an original vector path **in the brand colour** —
  Facebook "f", YouTube rounded-rect + play triangle, Instagram camera
  outline, TikTok music note, WhatsApp phone-in-bubble, X letter,
  Dailymotion "d"-style player glyph, Vimeo player glyph. The same glyph
  treatment is used in the hero collage tiles.
- **Signature elements:** yellow (#FFC926) circular search button with
  black glyph; yellow floating circular download button in the browser
  (with a red count badge); yellow circular play button over the video
  page thumbnail; a small **yellow circle download button at the right of
  every download-sheet format row** and every search/home result row;
  yellow selected states and tab underlines; **yellow progress bars** in
  the Downloads manager; yellow wordmark + launcher icon (yellow adaptive
  icon with a white download arrow).
- Artwork is original (drawn for this app, in that style); the Saitube name
  and branding are the user's own. No SnapTube name, logo or assets are used.

## Feature status

| # | Feature | Status | Notes |
|---|---|---|---|
| 1 | Home: search pill, paste-link card, site tiles, trending (NewPipe YouTube kiosk) | Done | Trending via `KioskInfo.getInfo(YouTube, defaultKioskId)` verified against the jar. |
| 2 | Universal search — All / YouTube / SoundCloud tabs, Video/Music toggle | Done | YouTube filters use the real `YoutubeSearchQueryHandlerFactory.VIDEOS` / `MUSIC_SONGS` constants; SoundCloud uses its own search factory. |
| 3 | Video page: thumbnail, title, channel, views, likes, expandable description, related, subtitles list | Done | Description from `StreamInfo.getDescription().content()`. |
| 4 | Built-in streaming player (best DASH/HLS/progressive in Media3) | Done | DASH module included. |
| 5 | Download sheet: EVERY video stream (progressive first, then video-only clearly labelled "no audio"), audio with real bitrates, subtitles (.vtt/.srt as served) | Done | No resolution cap — labels show the source's real resolution text (144p…8K as offered). Sizes: extractor v0.27.1 exposes no content-length on streams, so each row probes size in the background with a 1-byte ranged GET (Content-Range) and fills it in; unknown sizes show "size unknown", never a fake number. |
| 6 | Paste link + clipboard detection banner on resume | Done | Routing via `StreamingService.getLinkTypeByUrl` (verified API). |
| 7 | Share target (ACTION_SEND + VIEW for youtube/soundcloud/media.ccc.de hosts) | Done | Manifest intent filters. |
| 8 | Built-in browser: tabs, address bar, bookmarks (+presets), WebView download listener | Done | |
| 9 | Browser video detection (JS: <video>, <source>, og:video, media links) + floating yellow button with count | Done | Detection runs after each page load and on tap. |
| 10 | Download engine: parallel (1–5, default 3), Range pause/resume, retry ×3, speed/ETA, persisted task list (JSON), foreground notification with Pause/Cancel, Wi-Fi-only option | Done | Files download to a `.part` in app storage, then publish to **Downloads/Saitube/** via MediaStore (API 29+) or the public folder (older). |
| 11 | Library: video/audio tabs, sort (date/size/name), storage line, play, share, rename, delete | Done | Rename uses MediaStore display-name update on Android 10+, file rename below. |
| 12 | Built-in player: gestures (brightness/volume/seek), double-tap ±10s, speed, screen lock, PiP, background-play hand-off | Done | PiP is real Android PiP (button + auto on leave while playing). |
| 13 | Background audio via media-session service | Done | `PlaybackService` owns ExoPlayer + Media3 `MediaSession`, foreground notification with play/pause/stop. |
| 14 | Continuous playback (auto-next in queue), Settings toggle, default on | Done | Video queue advances on STATE_ENDED; music queue is an ExoPlayer playlist in the service. |
| 15 | Playlist download: playlist page, checkboxes, load-more pages, Download-all in one chosen format | Done | Uses `PlaylistInfo` + `PlaylistInfo.getMoreItems` (verified APIs). |
| 16 | Multi-select batch download in search results | Done | Format choices: 720p / best / audio. |
| 17 | WhatsApp Status Saver: SAF folder picker (persisted), legacy .Statuses paths, save to Downloads/Saitube/Status | Done | SAF listing uses framework `DocumentsContract` directly (no extra dependency). |
| 18 | Lyrics (LRCLIB): fetched for audio downloads and in the music player; .lrc saved next to the track (app lyrics cache), synced scrolling view | Done | `/api/get` then `/api/search` fallback, no key. Best-effort: no lyrics = a plain "No lyrics found" line, never an error. Note: on Android 10+ an .lrc cannot be written *beside* a MediaStore file without extra permissions, so the .lrc lives in the app's lyrics cache keyed by file name — the player finds it automatically. |
| 19 | Vault: PIN (salted SHA-256), move downloads in/out, play inside after PIN | Done | "Move to Vault" copies into app-private storage; the Library original remains (stated in the UI toast) — deleting the public copy automatically is not possible on Android 10+ without a per-file user confirmation, so it is a copy, honestly labelled. |
| 20 | Music player extras: own playlists (create/add/remove/play), repeat off/all/one, shuffle, sleep timer (5–60 min), ±10s | Done | |
| 21 | Settings: night mode (persisted, app-wide), parallel count, Wi-Fi-only, default quality preselect, continuous play, Console, About | Done (one partial) | Default-quality is stored and used by batch/playlist pickers; in the manual sheet it does not auto-scroll/highlight yet — every format is listed regardless, so nothing is hidden. |
| 22 | Crash safety: CrashLog (file + next-launch dialog) and in-app Console (log view, Copy/Clear) | Done | Written fresh for this project. |
| 23 | Night mode | Done | All screens are programmatic views coloured from one theme helper; the browser's web content itself is not darkened (per brief). |

## Local verification (fresh dir `snap-downloader-verify-v1/`)

| Check | Result |
|---|---|
| aapt2 compile of all resources (51 drawables, values, manifest assets) | OK |
| aapt2 link with R generated from THIS project's resources (verification-only manifest copy with `package=` injected, as AGP supplies it from `namespace`) | OK — badging: package `com.videodownloader.app`, **application-label 'Saitube'**, compileSdk 34 |
| Standalone Kotlin compile of ALL 28 sources + generated R against the REAL jars (NewPipeExtractor v0.27.1, OkHttp 4.12.0, Media3 1.4.1 classes.jars, AndroidX core/media, Guava, kotlin-stdlib 2.0.20, android.jar API 34) | **exit 0, 0 errors**, 90 class files (24 warnings, all deprecation notices — e.g. the extractor deprecates direct `Stream.url` field access; the code uses it with null-guards and it compiles clean) |
| Emoji scan of all sources + resources | **0 hits** |
| Gradle run locally | Not attempted — the sandbox blocks Gradle (documented environment limit); the GitHub Actions workflow runs `./gradlew assembleDebug` with Java 17 + Gradle 8.7 and publishes Release v1.0 with the APK (glob path `app/build/outputs/apk/debug/*.apk`). |

## Honest limits

- **No FFmpeg** → no muxing: video-only (DASH) streams download as
  video-only files and are labelled as such in the sheet; the muxed
  (progressive) options are always listed first. No audio re-encoding:
  audio downloads keep the served format (.m4a/.opus/.webm) with its real
  bitrate — there are **no fake "MP3 320kbps" conversion options**.
- **Extractor coverage:** YouTube, SoundCloud, media.ccc.de, PeerTube and
  Bandcamp are parsed natively. Facebook / Instagram / TikTok / X /
  Dailymotion / Vimeo work through the built-in browser + media
  detection — they may require login inside the WebView and some pages
  never expose a direct media URL (their players use segmented streams),
  in which case detection honestly finds nothing.
- **YouTube behaviour:** on some networks/IPs YouTube occasionally demands
  a sign-in or shows a bot check to the extractor — that is extractor-side
  behaviour, not an app bug; the video page offers "Open in browser" as a
  fallback.
- **Sizes in the sheet** come from a ranged probe; a few hosts refuse
  range requests, and those rows keep "size unknown" until the download
  itself reports the real total.
- On-device behaviour (gestures, PiP, notifications, SAF picker) is
  compile-verified only; it needs the user's phone test after the
  GitHub build, like every previous project.
