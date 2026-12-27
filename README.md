# Smart Photo Archive (Android TV)

A local-first photo and video archive built for Android TV, including the Netbox Shine U class of 2 GB RAM devices.

## What is in this first version

- D-pad-first gallery grouped by month, progressively paged for large libraries, with full-screen photo/video details and simple collections.
- Browse media granted through Android's media library permission and folders explicitly selected from internal or USB storage.
- Local face detection and image labels using bundled ML Kit models; no model download or account is required at runtime. Each thumbnail is capped at 640×480, and face detection and labeling run sequentially to bound peak memory.
- Resumable indexing plus low-memory AI batches of up to four media items per worker, scheduled as regular background WorkManager work. The queue persists across process death and device reboot and resumes when Android's scheduler allows it.
- Original media is read-only; metadata, labels, and collections are stored in the app's private SQLite database.

Face detection counts faces; it does not identify people. The default image-labeling model provides general object/scene labels, not guaranteed perfect classifications. Video files are catalogued and playable; their thumbnail is analyzed as a representative frame in this milestone.

## Build

Open the repository in Android Studio with JDK 17 and Android SDK 35 installed, then build the `app` debug variant. The app targets Android TV 14 and supports Android 10+.

On the box, grant photo/video access or add a local/USB folder. Indexing is intentionally incremental and may take a long time on a low-power TV box. Android can defer background work; the app resumes from its persisted queue when the system schedules it.
