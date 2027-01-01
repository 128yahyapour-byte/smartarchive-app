# Bundled face recognition model

`arcface_r100_int8.tflite` — ArcFace R100 (InsightFace, trained on MS1MV3), INT8 quantized TFLite.
It is downloaded into this folder by `.github/workflows/release.yml` before the release build:

- Source: https://huggingface.co/marcelohaps/face-recognition-bench-models/tree/main/tflite
- SHA-256: e5cd4355da3a214dbaa81202422b4b12e08bba910cdea21c82cb00a1f38fa7d4
- Input: [1, 112, 112, 3] UINT8 (BGR, 5-point ArcFace alignment)
- Output: [1, 512] UINT8 (dequantized cosine embedding)
- License: InsightFace pretrained models are for research / non-commercial use.

The app runs the model on-device only. Embeddings never leave the device.
