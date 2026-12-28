# Bundled face recognition model

`facenet_512.tflite` is the FaceNet-512 (InceptionResNetV1) model converted for TensorFlow Lite
by the Shubham Panchal `FaceRecognition_With_FaceNet_Android` project:

- Source: https://github.com/shubham0204/FaceRecognition_With_FaceNet_Android
- Original project license: Apache License 2.0
- Underlying FaceNet-512 weights: DeepFace (`serengil/deepface`, MIT) / InceptionResNetV1
  trained on VGGFace2

The app runs the model on-device only. Embeddings never leave the device.
