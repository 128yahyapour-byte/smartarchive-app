# Smart Photo Archive (Android TV)

A local-first photo and video archive built for Android TV, including the Netbox Shine U class of 2 GB RAM devices. Everything is designed for a D-pad remote, runs on the device, and keeps original files untouched unless you explicitly confirm an organize or cleanup action.

## Features

- **Timeline gallery**: month-grouped, progressively paged timeline with a full-screen viewer, EXIF-aware photos with zoom controls, and Media3 ExoPlayer video playback. Grid thumbnails use a bounded disk and memory cache tuned for very large libraries.
- **Local face recognition**: ML Kit face detection (accurate mode, all landmarks and classifications) plus a bundled **ArcFace R100 (InsightFace, MS1MV3) INT8** TensorFlow Lite model with five-point alignment. Embeddings are grouped automatically with conservative, age-aware thresholds, and People lets you rename, merge, split, move, and review faces. Corrections survive rescans and model upgrades.
- **Labels, scenes and occasions**: on-device ML Kit image labeling and object detection are refined into Persian labels and high-precision categories/occasions. Videos are sampled at several frames for faces, labels, and scene changes with storyboard thumbnails.
- **Search and saved filters**: search by file name, person, label, date range, and media type; inspect why each result matched, correct wrong labels, save filter presets, and multi-select results for collections or clips.
- **Places in Persian**: reads GPS from original EXIF (using `ACCESS_MEDIA_LOCATION` for MediaStore items), clusters nearby photos, and resolves Persian place names/addresses through Android Geocoder, OpenStreetMap Nominatim (cached), and a bundled offline Persian/World city index. Photos without location receive time-cluster place suggestions you can accept or dismiss.
- **Memories, cameras, favorites**: “On this day” memories for past years (matching today's month and day), grouping by camera make/model from EXIF, favorites with their own slideshow source, manual tags, and sensitive flags.
- **Duplicates and similarity**: exact duplicates, similar photos, and similar video scenes are grouped with metadata and location shown side by side.
- **Safe cleanup with USB backup**: before deleting any files you selected, the app copies and verifies them on a USB SAF folder, asks for explicit confirmation, verifies each file again before deletion, and records per-file results in cleanup history. Restore lists backup and cleanup sessions on the drive, skips existing destination names, and verifies hashes.
- **USB backup, verify and restore**: exports archive catalog/tags, thumbnails, and selected media to a USB tree URI, verifies every file with SHA-256 after writing, and writes a manifest used for later restore and re-verification. Optional periodic auto-backup backs up only new/changed non-sensitive media (24 hours or 7 days) and records each run in history.
- **Folder arrangement**: builds a preview plan from date-based folder names with optional dominant tag/place suffixes and 1,000-file folder limits; after explicit confirmation, tree-source files are moved in the background with `DocumentsContract.moveDocument`, resumable across restarts, and archive URIs are updated.
- **Clip studio**: builds 1080p/30fps H.264 MP4 clips on device with MediaCodec/MediaMuxer from photos and trimmed video segments, optional background music, beat detection and beat-snapped cuts, cinematic transitions and looks, camera motion, Persian title/end cards and captions, automatic clip selection from a person/memories/search, a timeline editor, and progress with cancel/resume.
- **Screensaver, dashboard, file manager, updater**: idle DreamService slideshow excluding sensitive media, archive health dashboard, read-only file browser, and in-app update checks/download/install from the configured manifest with a GitHub releases fallback.
- **Heavy processing mode**: start full-screen processing mode to block app navigation, keep the screen on, close other background apps, and speed up scanning/analysis; stop it at any time to keep the app fast, or exit the window while processing continues in the background. New/changed media are picked up by an incremental MediaStore scan on resume.

## On-device processing

- Indexing is checkpointed in the app database and runs as WorkManager background jobs that continue after process death or reboot. Heavy analysis runs in time-budgeted batches with thermal deferral and memory safeguards for 2 GB devices.
- The ArcFace R100 model is fetched by the release workflow from Hugging Face (`marcelohaps/face-recognition-bench-models/tflite/arcface_r100_int8.tflite`, 65,882,880 bytes, SHA-256 `e5cd4355da3a214dbaa81202422b4b12e08bba910cdea21c82cb00a1f38fa7d4`). Its InsightFace license is for non-commercial/research use.
- Face detection finds faces; identity grouping is conservative and can be wrong across extreme age gaps, occlusion, or very small faces. Matches remain reviewable in People.
- Network access is optional: update checks, optional Nominatim reverse geocoding, and the GitHub fallback manifest are the only network uses. All other processing stays local.

## Build

Open the repository in Android Studio with JDK 17 and Android SDK 35 installed, or run the GitHub Actions release workflow which downloads the ArcFace model, runs unit tests, builds and signs the release APK, and publishes `app.apk` and `version.json` to the `latest` release tag.

```bash
./gradlew testReleaseUnitTest assembleRelease
```

Pure-Kotlin decision logic for face matching and label/occasion refinement is covered by JVM unit tests under `app/src/test`.

On the TV box, grant photo/video access or add a local/USB folder. Indexing is incremental and may take a long time on a low-power box; the app resumes from its persisted queue whenever Android schedules background work.
