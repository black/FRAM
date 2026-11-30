# FRAM

**An offline, AI-powered photo and video organiser for Android.**

FRAM tags your photos and videos with a small vision model that runs **entirely on your phone**
(via [Cactus](https://cactuscompute.com)), groups them into folders and automatic collections, and
makes your whole library searchable. Nothing is uploaded; after a one-time model download the app
works fully offline.

Creator: **Abhinav Kumar** · Version 1.0

---

## Contents

- [Features](#features)
- [Getting started](#getting-started)
- [Using FRAM](#using-fram)
- [Permissions and privacy](#permissions-and-privacy)
- [How it works](#how-it-works)
- [Project structure](#project-structure)
- [Customising](#customising)
- [Performance notes](#performance-notes)
- [Testing](#testing)
- [Troubleshooting](#troubleshooting)
- [Tech stack](#tech-stack)

---

## Features

**Organise**
- **Folders** – your library grouped by where files come from: Camera, Screenshots, WhatsApp Images,
  Download, Instagram, Movies… Folders with the same name are merged (e.g. WhatsApp's old and new storage locations).
- **Images / Videos** – every image or every video, newest first.
- **Auto collections** – any tag shared by two or more items becomes a collection automatically, plus
  built-in **Images** and **Videos** collections.
- **Grid or list view**, with 1, 2 or 3 grid columns (remembered per screen type).

**Tag and search**
- **On-device AI tagging** – 5–8 tags per photo or video (videos are tagged from their thumbnail).
- **Manual tags** – add several at once (comma-separated), remove with one tap.
- **Search** across tags and file names; multi-word searches narrow results (`beach sunset`), and
  `video` matches every video. Popular tags are suggested as you type.
- **Resumable tagging** – progress is stored per item, so tagging continues where it stopped after a
  restart. Items the AI fails on are skipped on later runs (re-tag them by hand from the viewer).

**Select and manage** – long-press any item to multi-select, then:
- add tags, remove tags, or queue for AI tagging
- move to an existing folder or a new one
- delete (Android 11+: to the system trash, restorable for about 30 days)
- share, select all

**View**
- Full-screen viewer: swipe between items, tap to hide the overlay, edit tags, open a tag's collection.
- Videos show a duration badge and play in your phone's video player.
- Animated GIF and WebP thumbnails play in the grid.

**Privacy controls**
- **Hidden folders on device** (optional) – also show media in folders hidden from galleries
  (`.nomedia` or dot-folders, e.g. WhatsApp *Sent* and *Status*).
- **Hide inside FRAM** – long-press a folder or collection to hide it. The eye button in the top bar
  reveals hidden items for the current session only.

**Look and feel** – dark-only Material 3 design, branded splash screen, built entirely with Jetpack Compose.

---

## Getting started

### Requirements
| | |
|---|---|
| Phone | Android 7.0+ (API 24), **ARM64** (`arm64-v8a`). Cactus ships ARM64 native libraries only. |
| Storage | ~0.5–2 GB free for the AI model, depending on the model you pick |
| Build | Android Studio (recent) or the Gradle wrapper; JDK 21 |

> x86 emulators won't run the AI. Use a real phone or an ARM64 emulator image.

### Build and install
```powershell
# Debug build + unit tests
.\gradlew :app:assembleDebug :app:testDebugUnitTest

# Optimised build, signed with the debug key (installs over the debug app, keeps your data)
.\gradlew :app:installFast
```
Use the **`fast`** build to judge speed: debug builds run Compose without optimisation and stutter
(see [Performance notes](#performance-notes)).

### First run
1. Allow access to **photos and videos** when asked.
2. Open the **AI** tab and download a model. The one marked **Fastest · recommended for tagging** is
   the best choice for large libraries. This is the only step that needs internet.
3. Tagging starts automatically (turn off *Auto-tag new photos and videos* to control it yourself).
   A progress strip above the bottom bar shows `Tagging · done of total · seconds per item` with a Stop button.
4. Optional: on **Photos → Folders**, tap **Show them** on the *Show hidden folders?* card to include
   hidden folders (needs *All files access*).

---

## Using FRAM

| I want to… | How |
|---|---|
| Browse by source | **Photos → Folders**, tap a folder |
| See only images / only videos | **Photos → Images** or **Videos** |
| Change layout | Top bar: list/grid toggle, columns button (1–3) |
| Tag one photo | Open it → **Add tag** or **Auto-tag** |
| Tag many photos | Long-press one, tap others → tag icon in the top bar |
| Remove a tag | In the viewer tap ✕ on the tag, or select items → ⋮ → **Remove tags** |
| Move or delete | Select items → ⋮ → **Move to folder**, or the delete icon |
| Find something | **Search** tab: type tags or names, tap suggestions |
| Hide a folder/collection | Long-press its card → **Hide** · eye icon to reveal |
| Include hidden folders | Folders card *Show hidden folders?* or **AI → Include hidden folders** |
| Switch AI model | **AI** tab → **Download** / **Use** |

---

## Permissions and privacy

| Permission | Why | When |
|---|---|---|
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` (Android 13+), `READ_EXTERNAL_STORAGE` (≤ 12) | Read your library | First launch |
| `READ_MEDIA_VISUAL_USER_SELECTED` (Android 14+) | Supports "Select photos" (limited access); FRAM shows a banner to allow more | First launch |
| `MANAGE_EXTERNAL_STORAGE` (*All files access*) | **Optional.** Read hidden (`.nomedia` / dot) folders, which Android never lists for apps; move files anywhere | Only if you enable hidden folders |
| `INTERNET` | **Only** the one-time model download | When downloading a model |

- All AI inference runs on the device. Cactus telemetry is switched off (`FramApp.kt`).
- Tags and settings stay in the app's private storage (SQLite + SharedPreferences).
- Deleting regular items goes through Android's trash (Android 11+). Hidden-folder files have no trash,
  so FRAM asks for confirmation and deletes them permanently.

> **Play Store note:** *All files access* is restricted on Google Play and needs a policy declaration.
> It's fine for personal builds.

---

## How it works

```
 MediaStore ──┐                       ┌─► VisibleLibrary ─► screens (Compose)
              ├─► PhotoRepository ────┤    (in-app hiding)
 Hidden-folder│   (SQLite + memory)   └─► TaggingManager ─► CactusImageTagger ─► Cactus VLM (on device)
 scanner ─────┘
```

1. **Scan** – `MediaStoreSource` reads indexed images and videos. When enabled, `HiddenMediaScanner`
   walks storage for media in hidden folders, skipping thumbnail caches, trash/pending files and
   `Android/data`. The DB only writes rows that changed, so re-scans are cheap.
2. **Store** – `PhotoDatabase` (plain `SQLiteOpenHelper`, schema v3) keeps items, tags (with source
   AI/USER) and per-item AI state. `PhotoRepository` mirrors it in memory as a `StateFlow` for instant
   search and updates only the changed item after each write.
3. **Show** – `VisibleLibrary` removes folders and collections hidden in FRAM; `FolderBuilder` and
   `CollectionBuilder` derive folders and tag collections.
4. **Tag** – `TaggingManager` processes one item at a time. `ImagePreprocessor` makes a 512 px JPEG
   from the system thumbnail, `CactusImageTagger` prompts the model for comma-separated tags, and
   `Tags.parse` cleans them up. Inference threads run at background priority (`WorkerPriority`).

### Database (v3)
| Table | Columns |
|---|---|
| `photos` | `id` (MediaStore id; negative path hash for hidden files), `uri`, `name`, `date_taken`, `width`, `height`, `ai_tagged` (0 pending / 1 tagged / 2 failed), `media_type` (0 image / 1 video), `duration_ms`, `folder_id`, `folder_name` |
| `photo_tags` | `photo_id` → `photos.id` (cascade delete), `tag`, `source` (AI / USER) |

Migrations live in `PhotoDatabase.onUpgrade` and keep existing tags.

---

## Project structure

`app/src/main/java/com/example/fram/`

| Path | Contents |
|---|---|
| `FramApp.kt` | `Application` (Cactus init, Coil image loader with video + GIF/WebP support) and `AppContainer`: manual dependency injection for every singleton |
| `MainActivity.kt` | Splash, then the Compose app |
| `ai/` | `CactusModelService` (download / load / run model), `ImageTagger` + prompt, `ImagePreprocessor`, `TaggingManager` (queue), `WorkerPriority` |
| `data/` | `PhotoRepository`, `VisibleLibrary` |
| `data/local/` | `PhotoDatabase` (SQLite) |
| `data/media/` | `MediaStoreSource`, `HiddenMediaScanner`, `MediaThumbnails`, `MediaActions` (trash, move, share) |
| `data/model/` | `Photo`, `MediaFolder`, `PhotoCollection`, enums |
| `data/settings/` | `SettingsStore` (layout, model, auto-tag, hidden items) |
| `domain/` | Pure, unit-tested logic: `Tags`, `PhotoSearch`, `CollectionBuilder`, `FolderBuilder` |
| `ui/FramRoot.kt`, `ui/Navigation.kt` | App shell (NavHost, bottom bar, tagging banner, permissions) and routes |
| `ui/common/` | Shared composables: `PhotoGrid`, `AlbumGrid`, `LayoutActions`, `TagChip`, dialogs, `MediaPermission`, video thumbnail fetcher |
| `ui/selection/` | Multi-select state and selection bar |
| `ui/photos`, `ui/collections`, `ui/search`, `ui/viewer`, `ui/settings`, `ui/splash` | One package per screen |
| `ui/theme/` | Colours, typography, shapes, spacing |

---

## Customising

| Change | Where |
|---|---|
| AI prompt / max tags | `ai/ImageTagger.kt`, `domain/Tags.MAX_AI_TAGS` |
| Preferred default model | `ai/CactusModelService.PREFERRED_MODEL` |
| Photos needed for a collection | `domain/CollectionBuilder.DEFAULT_MIN_PHOTOS` |
| Folders skipped by the hidden scan | `data/media/HiddenMediaScanner` (`SKIP_DIR_NAMES`) |
| Colours and spacing | `ui/theme/Theme.kt` (`FramColors`, `Space`) |
| Splash text / duration | `ui/splash/SplashScreen.kt`, `res/values/strings.xml` |
| Different AI backend | Implement `ImageTagger`, wire it in `AppContainer` |

---

## Performance notes

- **Model size decides tagging speed.** On a mid-range phone: ~5–14 s per item with the smallest
  vision model, ~70 s with the 1.6B model. A 15k-item library takes many hours, so let it run while charging.
- **Use the `fast` build** to judge the UI: debug builds took ~3 s to start and dropped frames, while
  the `fast` build starts in ~0.5 s.
- The hidden-folder scan walks storage on each library refresh (~2 s for ~4,600 hidden items on a test phone).

---

## Testing

```powershell
.\gradlew :app:testDebugUnitTest
```
- `TagsAndSearchTest` – tag parsing / normalisation and search scoring.
- `HiddenMediaScannerTest` – which files count as hidden media and what is skipped.

---

## Troubleshooting

| Problem | Fix |
|---|---|
| No photos appear | Access may be set to *Select photos* with nothing selected. Tap **Allow all / select more**, or **Settings** in the banner. |
| Hidden folders don't appear | Grant *All files access*: **Folders → Show them**, or Android Settings → Apps → FRAM → *All files access*. |
| Tagging is very slow | Switch to the model marked **Fastest** in the AI tab. |
| AI doesn't start | Download and select a model in the AI tab; the progress strip shows errors. |
| App crashes on an emulator | The emulator is probably x86; use an ARM64 image or a real phone. |
| A video won't play | Install a video player app; FRAM uses the system player. |

---

## Tech stack

| | Version |
|---|---|
| Android Gradle Plugin (built-in Kotlin 2.2.10) | 9.5.3 |
| Jetpack Compose BOM / Material 3 | 2025.05.01 |
| Navigation Compose | 2.9.0 |
| Lifecycle | 2.11.1 |
| Coil 3 (+ GIF/WebP) | 3.3.0 |
| Kotlin Coroutines | 1.9.0 |
| Cactus (on-device AI) | 1.4.3-beta |
| compileSdk / targetSdk / minSdk | 37 / 37 / 24 |
