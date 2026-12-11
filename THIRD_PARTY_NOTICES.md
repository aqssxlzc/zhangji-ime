# Third-Party Notices / 第三方说明

本仓库的源码不包含第三方模型与二进制。构建时由 `scripts/fetch-deps.sh` 下载：

## sherpa-onnx

- https://github.com/k2-fsa/sherpa-onnx
- License: Apache-2.0
- Used for: C++/JNI ASR and punctuation runtime; Android AAR `sherpa-onnx-2.0.2.aar`

## ONNX Runtime

- https://github.com/microsoft/onnxruntime
- License: MIT
- Used for: `libonnxruntime.so` included in the sherpa-onnx Android AAR

## Kotlin Standard Library

- https://github.com/JetBrains/kotlin
- License: Apache-2.0
- Used for: runtime dependency of the sherpa-onnx AAR

## X-ASR Zh-En punctuation model (Zipformer-Transducer, int8)

- https://github.com/Gilgamesh-J/X-ASR
- License: Apache-2.0
- Packaged for sherpa-onnx: `k2-fsa/sherpa-onnx` release `asr-models`
  - offline: `sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03`
  - streaming: `sherpa-onnx-x-asr-960ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05`
- Model choice matches the offline default in the fcitx5-vinput model registry.
- Punctuation is part of the model vocabulary; no separate punctuation model is used.

## Android framework / SDK

- Android `android.jar` and build tools are downloaded from Google; use is subject to the Android SDK terms.

## Notes

The app itself is a device-specific personal project. The model files are **not** committed to this repository; the build script downloads them. Their licenses are independent from the source code license.
