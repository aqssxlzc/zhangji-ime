package com.rgds.voiceime;

/**
 * X-ASR / Zipformer 系模型会在汉字之间、标点前后插入空格，
 * 这里按 fcitx5-vinput 的 cjk-trim 规则清理中文空格。
 */
public final class TextCleanup {

    /** 与 fcitx5-vinput cjk-trim 相同的 CJK 标点范围。 */
    private static final String CJK_PUNCT =
            "[\\u3000-\\u303f\\uff01-\\uff65\\u2000-\\u206f\\ufe10-\\ufe1f\\ufe30-\\ufe4f]";

    /** CJK 统一汉字及扩展区。 */
    private static final String HAN =
            "[\\u4e00-\\u9fff\\u3400-\\u4dbf\\uf900-\\ufaff]";

    private TextCleanup() {
    }

    /** 去掉 CJK 标点前后的空格，以及相邻汉字之间的空格；英文内部空格保留。 */
    public static String cjkTrim(String text) {
        if (text == null || text.isEmpty()) {
            return text == null ? "" : text;
        }
        String s = text;
        s = s.replaceAll("(" + CJK_PUNCT + ")\\s+", "$1");
        s = s.replaceAll("\\s+(" + CJK_PUNCT + ")", "$1");
        s = s.replaceAll("(" + HAN + ")\\s+(?=" + HAN + ")", "$1");
        return s.trim();
    }

    /** 关闭标点时使用：去掉 Unicode 标点并压缩空白。 */
    public static String stripPunctuation(String text) {
        if (text == null || text.isEmpty()) {
            return text == null ? "" : text;
        }
        // 标点换成空格而不是直接删掉，避免英文单词粘连；
        // 汉字之间的空格随后会被 cjkTrim 去掉。
        String s = text.replaceAll("\\p{P}", " ");
        s = s.replaceAll("\\s+", " ");
        return cjkTrim(s);
    }
}
