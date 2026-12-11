#!/usr/bin/env bash
# 下载并解包构建所需依赖与本地模型。
# 模型文件体积较大，不提交到仓库。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
V="$ROOT/vendor"
A="$ROOT/app/assets"
C="$ROOT/.cache"

PLATFORM_URL="https://dl.google.com/android/repository/platform-34-ext7_r03.zip"
AAR_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.2/sherpa-onnx-2.0.2.aar"
KOTLIN_URL="https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/2.2.21/kotlin-stdlib-2.2.21.jar"
# X-ASR 中英（词表自带标点）int8，fcitx5-vinput registry 默认离线模型
XASR_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03.tar.bz2"
# 960ms 流式版，边录边解码
XASR_STREAM_URL="https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-x-asr-960ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05.tar.bz2"

for t in curl unzip tar; do
    command -v "$t" >/dev/null 2>&1 || {
        echo "缺少命令: $t" >&2
        exit 1
    }
done

mkdir -p "$V/aar" "$V/jni/arm64-v8a" "$A/x-asr" "$A/x-asr-stream" "$C"

fetch() { # url output
    local url="$1" out="$2"
    if [ -s "$out" ]; then
        echo "已存在: $out"
        return 0
    fi
    echo "下载: $url"
    mkdir -p "$(dirname "$out")"
    curl -L --fail --retry 3 --retry-delay 2 -o "$out.part" "$url"
    mv "$out.part" "$out"
}

# 1. android.jar (API 34)
if [ ! -f "$V/android.jar" ]; then
    fetch "$PLATFORM_URL" "$C/platform-34.zip"
    rm -rf "$C/sdk"
    mkdir -p "$C/sdk"
    unzip -o -q "$C/platform-34.zip" 'android-34/android.jar' -d "$C/sdk"
    cp "$C/sdk/android-34/android.jar" "$V/android.jar"
    echo "已生成: $V/android.jar"
fi

# 2. sherpa-onnx AAR：classes.jar + arm64 JNI
if [ ! -f "$V/aar/classes.jar" ] || \
   [ ! -f "$V/jni/arm64-v8a/libonnxruntime.so" ] || \
   [ ! -f "$V/jni/arm64-v8a/libsherpa-onnx-jni.so" ]; then
    fetch "$AAR_URL" "$C/sherpa-onnx.aar"
    unzip -o -q "$C/sherpa-onnx.aar" 'classes.jar' -d "$V/aar"
    rm -rf "$C/aarjni"
    unzip -o -q "$C/sherpa-onnx.aar" \
        'jni/arm64-v8a/libonnxruntime.so' \
        'jni/arm64-v8a/libsherpa-onnx-jni.so' \
        -d "$C/aarjni"
    cp "$C/aarjni/jni/arm64-v8a/libonnxruntime.so" "$V/jni/arm64-v8a/"
    cp "$C/aarjni/jni/arm64-v8a/libsherpa-onnx-jni.so" "$V/jni/arm64-v8a/"
    echo "已解包: $V/aar/classes.jar + $V/jni/arm64-v8a/"
fi

# 3. Kotlin stdlib
fetch "$KOTLIN_URL" "$V/kotlin-stdlib-2.2.21.jar"

# 4. X-ASR 中英 int8 ASR 模型（标点已包含在词表/解码中）
if [ ! -f "$A/x-asr/encoder.int8.onnx" ] || \
   [ ! -f "$A/x-asr/decoder.onnx" ] || \
   [ ! -f "$A/x-asr/joiner.int8.onnx" ] || \
   [ ! -f "$A/x-asr/tokens.txt" ]; then
    fetch "$XASR_URL" "$C/x-asr.tar.bz2"
    rm -rf "$C/x-asr"
    mkdir -p "$C/x-asr"
    tar -xjf "$C/x-asr.tar.bz2" -C "$C/x-asr"
    src="$(find "$C/x-asr" -maxdepth 2 -type d -name 'sherpa-onnx-x-asr-*' | head -n 1)"
    [ -n "$src" ] || {
        echo "X-ASR 模型解包失败" >&2
        exit 1
    }
    cp "$src/encoder-epoch-99-avg-1.int8.onnx" "$A/x-asr/encoder.int8.onnx"
    cp "$src/decoder-epoch-99-avg-1.onnx" "$A/x-asr/decoder.onnx"
    cp "$src/joiner-epoch-99-avg-1.int8.onnx" "$A/x-asr/joiner.int8.onnx"
    cp "$src/tokens.txt" "$A/x-asr/tokens.txt"
    echo "已解包 X-ASR 模型"
fi

# 5. X-ASR 960ms 流式模型（同样自带标点）
if [ ! -f "$A/x-asr-stream/encoder.int8.onnx" ] || \
   [ ! -f "$A/x-asr-stream/decoder.onnx" ] || \
   [ ! -f "$A/x-asr-stream/joiner.int8.onnx" ] || \
   [ ! -f "$A/x-asr-stream/tokens.txt" ]; then
    fetch "$XASR_STREAM_URL" "$C/x-asr-stream.tar.bz2"
    rm -rf "$C/x-asr-stream"
    mkdir -p "$C/x-asr-stream"
    tar -xjf "$C/x-asr-stream.tar.bz2" -C "$C/x-asr-stream"
    src="$(find "$C/x-asr-stream" -maxdepth 2 -type d -name 'sherpa-onnx-x-asr-*' | head -n 1)"
    [ -n "$src" ] || {
        echo "X-ASR 流式模型解包失败" >&2
        exit 1
    }
    cp "$src/encoder.int8.onnx" "$A/x-asr-stream/encoder.int8.onnx"
    cp "$src/decoder.onnx" "$A/x-asr-stream/decoder.onnx"
    cp "$src/joiner.int8.onnx" "$A/x-asr-stream/joiner.int8.onnx"
    cp "$src/tokens.txt" "$A/x-asr-stream/tokens.txt"
    echo "已解包 X-ASR 流式模型"
fi

echo
echo "依赖就绪："
ls -lh "$V/android.jar" "$V/aar/classes.jar" "$V/kotlin-stdlib-2.2.21.jar"
ls -lh "$V/jni/arm64-v8a/"
ls -lh "$A/x-asr/"
ls -lh "$A/x-asr-stream/"
