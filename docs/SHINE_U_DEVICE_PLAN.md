# NetBox Shine U Device Validation and Performance Plan

## Product target

SmartArchive is currently a personal-use Android TV photo archive. The first target is the owner's NetBox Shine U. The product is operated with a TV remote (D-pad/OK/Back); phone and tablet layouts are out of scope for this phase.

Do not infer the exact SoC, RAM, Android build, ABI, available storage, or NPU/DSP support from the product name alone. NetBox may ship hardware or firmware revisions. Record the values from the actual unit before selecting device-specific acceleration or changing the app's minimum SDK.

## Non-negotiable data-safety rules

- Never require uninstall/reinstall as a normal upgrade path.
- Never clear app data, delete the Room/SQLite database, or rewrite original media during indexing or model upgrades.
- Keep database migrations additive and covered by migration tests.
- Persist Storage Access Framework URI grants for USB volumes and handle a volume being disconnected without deleting its indexed records.
- Treat re-indexing and embedding regeneration as resumable background work.
- Keep the current release-signing incident and upgrade compatibility unresolved until a tested signing-lineage plan exists. Do not publish a replacement-signed APK as an in-place update without proving it can update the installed build.

## Capture the actual device profile

Connect the TV box with USB debugging enabled and collect:

```sh
adb shell getprop ro.product.manufacturer
adb shell getprop ro.product.model
adb shell getprop ro.product.device
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk
adb shell getprop ro.build.fingerprint
adb shell getprop ro.product.cpu.abilist
adb shell cat /proc/meminfo
adb shell df -h /data
adb shell dumpsys package com.smartarchive.tv
adb shell dumpsys activity | grep -i memory
```

Also record the TV resolution, refresh rate, free internal storage, USB filesystem and approximate archive size. Remove serial numbers and other device identifiers before sharing logs publicly.

## Runtime budget for a 2 GB-class TV box

These are engineering guardrails to validate, not claims about the exact Shine U hardware:

- Keep one AI inference worker active at a time by default.
- Avoid loading face, object, and image-label models simultaneously if memory measurements show pressure; schedule model stages sequentially.
- Decode only bounded image dimensions for analysis, apply EXIF orientation, and close every bitmap/tensor promptly.
- Keep thumbnail generation separate from full-resolution viewing.
- Use bounded queues and small resumable batches; persist progress before yielding to WorkManager.
- Never run full archive scans on the main thread.
- Measure peak PSS, Java/native heap, analysis time per media item, thermal throttling, and ANR/free-memory events on the real box.
- Prefer CPU-compatible quantized models unless device profiling proves a supported accelerator is both available and stable. Do not assume NNAPI/NPU acceleration exists.

## Face-recognition quality gate

The current app uses ML Kit for face detection and a local FaceNet-512 TFLite embedding model for identity matching. Detection and identity recognition are separate problems; a detected face is not automatically a correct identity.

Before changing thresholds or replacing the model:

1. Build a consented, locally stored evaluation set from the owner's own archive, with manually verified person labels.
2. Include difficult but ordinary cases: different ages, lighting, camera angles, glasses, small faces, group photos, and near-duplicate images.
3. Measure false merges, false splits, precision/recall at the chosen threshold, and the percentage of uncertain matches sent for review.
4. Keep uncertain matches reviewable; never silently merge people based only on a weak similarity score.
5. Compare model candidates on the TV box itself, not only on a development computer.
6. Version embeddings by model/preprocessing version. Regeneration must be resumable and must not discard user-confirmed person assignments.

Do not use a single universal similarity threshold without validating it against the archive and preprocessing pipeline.

## TV interaction and UX acceptance

- Every primary action is reachable using D-pad, OK, Back, and long-press where supported.
- Focus is always visible and does not disappear after dialogs, media playback, or returning from detail screens.
- No workflow depends on touch, hover, a mouse, or a phone-sized keyboard.
- Use readable typography and high-contrast focus states at the TV's actual viewing distance.
- Keep grid scrolling smooth while thumbnails load asynchronously.
- Handle remote key repeat, focus restoration, empty states, USB removal, permission denial, and playback errors.

## Benchmark procedure

Run the same test archive on the physical Shine U after a clean install and after an in-place upgrade:

- Cold launch and warm launch time.
- Time to first visible thumbnails and time to browse 1,000 items.
- Scroll smoothness and dropped frames during thumbnail loading.
- Face detection and embedding throughput, peak memory, and temperature over a sustained run.
- Search latency for people, labels, dates, and text (once OCR is implemented).
- Recovery after process kill, reboot, and USB disconnect/reconnect.
- Database and user-confirmed person/collection counts before and after upgrade.

Save benchmark results with app version, model version, Android build, archive size, and storage type. A performance change is accepted only if data integrity and face-matching quality do not regress.

## Phased implementation

1. **Hardware inventory:** collect the actual device profile and confirm the OS/API level, ABI, RAM, storage and available acceleration.
2. **Baseline:** install the current draft build on the box and record memory, indexing throughput, thermal behavior and TV navigation issues.
3. **Stability:** finish updater/signing safety and backup/indexing recovery; run migration and upgrade tests before distributing an APK.
4. **TV UX:** audit all Compose screens for D-pad focus, remote navigation, playback and large-screen readability.
5. **AI accuracy:** benchmark the existing detector/embedding pipeline; tune only from measured false-merge/false-split results.
6. **Search intelligence:** add OCR and richer semantic search only after the baseline memory budget is known.
7. **Release gate:** require successful CI, device installation/upgrade tests, archive integrity checks and a verified signing lineage before release.

## Current known repository baseline

- Android TV app, package `com.smartarchive.tv`.
- `minSdk = 29`, `targetSdk = 34`, `compileSdk = 35`.
- ABI filters currently include `armeabi-v7a` and `arm64-v8a`.
- Face detection, image labeling, object detection and TensorFlow Lite dependencies are present.
- The README describes sequential low-memory analysis and local metadata storage.
- Do not raise `minSdk` or narrow ABI filters until the actual Shine U profile and install base are verified.
