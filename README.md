# Smart Photo Archive (Android TV)

A local-first photo and video archive built for Android TV, with the NetBox Shine U as the first personal-use target. Exact hardware capabilities must be verified on the physical unit before enabling device-specific optimizations.

See [the Shine U device validation and performance plan](docs/SHINE_U_DEVICE_PLAN.md) for hardware inventory commands, memory guardrails, face-recognition quality gates, TV-remote acceptance criteria, and release benchmarks.

## What is in this first version

- D-pad-first gallery grouped by month, progressively paged for large libraries, with full-screen photo/video details and simple collections.
- Browse media granted through Android's media library permission and folders explicitly selected from internal or USB storage.
- Local face detection and image labels using bundled ML Kit models plus a bundled half-precision
  FaceNet-512 TensorFlow Lite model; no model download or account is required at runtime. Images
  are decoded up to 1280 px with EXIF rotation applied, faces are detected in accurate landmark
  mode, aligned on the eye line, and embedded locally. Videos are sampled at three points for
  face detection. Each thumbnail is otherwise capped to keep peak memory low, and analysis runs
  sequentially to bound memory on 2 GB TV boxes.
- Automatic, on-device face grouping with conservative thresholds and age-gap-aware matching:
  aligned face embeddings are compared with stored exemplars, uncertain matches are flagged for
  review, and low-confidence matches across large time gaps also require consistent facial
  geometry. User naming, merging, splitting, and confirmation are preserved across rescans and
  model upgrades.
- Curated visual understanding on-device: ML Kit image labeling and object detection are combined
  with a deterministic label-intelligence pass that normalizes concepts to Persian, removes noisy
  generic labels, derives a few high-precision scene/object categories (food, nature, animals,
  vehicles, indoor, sports, music, clothing, city, art, people), and detects occasions such as
  birthdays, weddings, parties, Christmas, Halloween, and graduations only when several visual cues
  agree. Video labeling samples up to three frames and merges their evidence.
- Resumable indexing plus low-memory AI batches of up to four media items per worker, scheduled as regular background WorkManager work. The queue persists across process death and device reboot and resumes when Android's scheduler allows it.
- Original media is read-only; metadata, labels, and collections are stored in the app's private SQLite database.

Face detection finds faces; face identity grouping is automatic but conservative, and like any
on-device model it can be wrong across extreme age gaps, heavy occlusion, or very small faces.
Matches remain reviewable in the People section. Occasion tags are derived from visual cues and
are deliberately conservative; they are not ground truth and remain editable as labels. The
default image-labeling model provides general object/scene labels, not guaranteed perfect
classifications. Video files are catalogued and playable; their faces and labels are sampled
from up to three frames.

## Build

Open the repository in Android Studio with JDK 17 and Android SDK 35 installed, then build the `app` debug variant and run unit tests with `./gradlew testDebugUnitTest` (after generating the Gradle wrapper, or from Android Studio). The app targets Android TV 14 and supports Android 10+.

The pure-Kotlin decision logic for face matching (age-gap thresholds and geometry gating) and visual label/occasion refinement is covered by JVM unit tests under `app/src/test`.

On the box, grant photo/video access or add a local/USB folder. Indexing is intentionally incremental and may take a long time on a low-power TV box. Android can defer background work; the app resumes from its persisted queue when the system schedules it.
