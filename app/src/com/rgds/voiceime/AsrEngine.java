package com.rgds.voiceime;

import android.content.res.AssetManager;
import android.os.SystemClock;

import com.k2fsa.sherpa.onnx.FeatureConfig;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizerResult;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;

/**
 * 封装 sherpa-onnx 的 X-ASR 中英 int8 模型，支持两种模式：
 *
 * MODE_OFFLINE：整段 Zipformer-Transducer，松手后一次性解码；
 * MODE_STREAM ：960ms 流式 Zipformer-Transducer，录音过程中边录边解码，
 *               松手后只需补一段尾部静音并收尾。
 *
 * 两种模式的 tokens.txt 都直接包含中英标点 token，标点随识别一起解码，
 * 不需要单独的标点模型。模型从 APK assets 读取，不落盘、不联网。
 */
public final class AsrEngine {

    public static final int ST_NOT_LOADED = 0;
    public static final int ST_LOADING = 1;
    public static final int ST_READY = 2;
    public static final int ST_ERROR = 3;

    public static final int MODE_OFFLINE = 0;
    public static final int MODE_STREAM = 1;

    private static final int SAMPLE_RATE = 16000;
    /** 960ms 流式模型的收尾静音；覆盖 chunk + right context。 */
    private static final int STREAM_TAIL_SAMPLES = (SAMPLE_RATE * 120) / 100;

    private static final String OFF_DIR = "x-asr/";
    private static final String STREAM_DIR = "x-asr-stream/";

    private static volatile int state = ST_NOT_LOADED;
    private static volatile String detail = "未加载";
    private static volatile long loadMs = -1;

    private volatile OfflineRecognizer offline;
    private volatile OnlineRecognizer online;
    private volatile int mode = MODE_OFFLINE;
    /** 正在使用的流式会话数；有会话时拒绝切换/释放模型。 */
    private int activeSessions;

    public static int getStateCode() {
        return state;
    }

    public static String getDetail() {
        return detail;
    }

    public static String getStateText() {
        switch (state) {
            case ST_LOADING:
                return "加载中…";
            case ST_READY:
                return "就绪" + (loadMs >= 0 ? "（" + loadMs + " ms）" : "");
            case ST_ERROR:
                return "失败：" + detail;
            default:
                return "未加载";
        }
    }

    public static String getModeLabel(int mode) {
        return mode == MODE_STREAM ? "流式" : "整段";
    }

    public int getMode() {
        return mode;
    }

    public boolean isReady() {
        return isReadyFor(mode);
    }

    public boolean isReadyFor(int requestedMode) {
        return requestedMode == MODE_STREAM ? online != null : offline != null;
    }

    public synchronized void load(AssetManager assets, int requestedMode) {
        final int newMode = requestedMode == MODE_STREAM ? MODE_STREAM : MODE_OFFLINE;
        if (newMode == mode && isReadyFor(newMode)) {
            return;
        }
        if (activeSessions > 0) {
            Diag.log("有识别会话进行中，暂缓切换模型");
            return;
        }
        state = ST_LOADING;
        detail = "加载中…";
        Diag.log("开始加载本地模型 X-ASR " + getModeLabel(newMode) + " int8 …");
        long t0 = SystemClock.elapsedRealtime();
        releaseEngines();
        mode = newMode;
        try {
            if (newMode == MODE_STREAM) {
                loadStreaming(assets);
            } else {
                loadOffline(assets);
            }
            loadMs = SystemClock.elapsedRealtime() - t0;
            state = ST_READY;
            detail = "就绪";
            Diag.log("模型加载完成（" + getModeLabel(newMode) + "），用时 " + loadMs + " ms");
        } catch (Throwable t) {
            state = ST_ERROR;
            detail = t.toString();
            Diag.log("模型加载失败（" + getModeLabel(newMode) + "）: " + t);
        }
    }

    private void loadOffline(AssetManager assets) {
        OfflineTransducerModelConfig tr = new OfflineTransducerModelConfig();
        tr.setEncoder(OFF_DIR + "encoder.int8.onnx");
        tr.setDecoder(OFF_DIR + "decoder.onnx");
        tr.setJoiner(OFF_DIR + "joiner.int8.onnx");

        OfflineModelConfig mc = new OfflineModelConfig();
        mc.setTransducer(tr);
        mc.setTokens(OFF_DIR + "tokens.txt");
        mc.setNumThreads(4);
        mc.setProvider("cpu");
        mc.setModelType("transducer");
        mc.setDebug(false);

        OfflineRecognizerConfig cfg = new OfflineRecognizerConfig();
        cfg.setFeatConfig(new FeatureConfig(SAMPLE_RATE, 80, 0f));
        cfg.setModelConfig(mc);
        cfg.setDecodingMethod("modified_beam_search");
        cfg.setMaxActivePaths(4);

        offline = new OfflineRecognizer(assets, cfg);
    }

    private void loadStreaming(AssetManager assets) {
        OnlineTransducerModelConfig tr = new OnlineTransducerModelConfig();
        tr.setEncoder(STREAM_DIR + "encoder.int8.onnx");
        tr.setDecoder(STREAM_DIR + "decoder.onnx");
        tr.setJoiner(STREAM_DIR + "joiner.int8.onnx");

        OnlineModelConfig mc = new OnlineModelConfig();
        mc.setTransducer(tr);
        mc.setTokens(STREAM_DIR + "tokens.txt");
        mc.setNumThreads(4);
        mc.setProvider("cpu");
        mc.setModelType("transducer");
        mc.setDebug(false);

        OnlineRecognizerConfig cfg = new OnlineRecognizerConfig();
        cfg.setFeatConfig(new FeatureConfig(SAMPLE_RATE, 80, 0f));
        cfg.setModelConfig(mc);
        cfg.setDecodingMethod("greedy_search");
        cfg.setEnableEndpoint(false);

        online = new OnlineRecognizer(assets, cfg);
    }

    /** 整段识别；仅 MODE_OFFLINE 可用。 */
    public synchronized String transcribe(float[] samples) {
        OfflineRecognizer r = offline;
        if (r == null) {
            throw new IllegalStateException("整段模型未就绪");
        }
        OfflineStream stream = r.createStream();
        try {
            stream.acceptWaveform(samples, SAMPLE_RATE);
            r.decode(stream);
            OfflineRecognizerResult res = r.getResult(stream);
            String text = res.getText();
            return text == null ? "" : text.trim();
        } finally {
            try {
                stream.release();
            } catch (Throwable ignored) {
            }
        }
    }

    /** 新建一个流式识别会话；仅 MODE_STREAM 可用。 */
    public synchronized StreamSession openStream() {
        OnlineRecognizer r = online;
        if (r == null) {
            throw new IllegalStateException("流式模型未就绪");
        }
        OnlineStream stream = r.createStream("");
        activeSessions++;
        return new StreamSession(r, stream);
    }

    /** 一次按住说话的流式会话。accept 在录音线程调用，finish 在上屏线程调用。 */
    public final class StreamSession {
        private final OnlineRecognizer recognizer;
        private final OnlineStream stream;
        private boolean closed;
        private int samples;

        private StreamSession(OnlineRecognizer recognizer, OnlineStream stream) {
            this.recognizer = recognizer;
            this.stream = stream;
        }

        public int getSampleCount() {
            return samples;
        }

        public synchronized void accept(float[] chunk) {
            if (closed || chunk == null || chunk.length == 0) {
                return;
            }
            stream.acceptWaveform(chunk, SAMPLE_RATE);
            samples += chunk.length;
            while (recognizer.isReady(stream)) {
                recognizer.decode(stream);
            }
        }

        /** 补尾部静音、收尾并返回识别文本。 */
        public synchronized String finish() {
            if (closed) {
                return "";
            }
            closed = true;
            try {
                float[] tail = new float[STREAM_TAIL_SAMPLES];
                stream.acceptWaveform(tail, SAMPLE_RATE);
                stream.inputFinished();
                while (recognizer.isReady(stream)) {
                    recognizer.decode(stream);
                }
                OnlineRecognizerResult res = recognizer.getResult(stream);
                String text = res.getText();
                return text == null ? "" : text.trim();
            } finally {
                try {
                    stream.release();
                } catch (Throwable ignored) {
                }
                synchronized (AsrEngine.this) {
                    activeSessions--;
                }
            }
        }

        public synchronized void cancel() {
            if (closed) {
                return;
            }
            closed = true;
            try {
                stream.release();
            } catch (Throwable ignored) {
            }
            synchronized (AsrEngine.this) {
                activeSessions--;
            }
        }
    }

    private void releaseEngines() {
        OfflineRecognizer o = offline;
        offline = null;
        if (o != null) {
            try {
                o.release();
            } catch (Throwable ignored) {
            }
        }
        OnlineRecognizer s = online;
        online = null;
        if (s != null) {
            try {
                s.release();
            } catch (Throwable ignored) {
            }
        }
    }

    public synchronized void release() {
        if (activeSessions > 0) {
            Diag.log("仍有识别会话，暂不释放模型");
            return;
        }
        releaseEngines();
        state = ST_NOT_LOADED;
        detail = "未加载";
        loadMs = -1;
    }
}
