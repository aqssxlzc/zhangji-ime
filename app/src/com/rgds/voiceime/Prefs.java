package com.rgds.voiceime;

import android.content.Context;

public final class Prefs {
    private static final String NAME = "voiceime";
    private static final String KEY_PUNCT = "punct";
    private static final String KEY_MODE = "asr_mode";

    private Prefs() {
    }

    public static boolean punct(Context context) {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_PUNCT, true);
    }

    public static void setPunct(Context context, boolean enabled) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_PUNCT, enabled).apply();
    }

    /** AsrEngine.MODE_OFFLINE / MODE_STREAM */
    public static int mode(Context context) {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
                .getInt(KEY_MODE, AsrEngine.MODE_OFFLINE);
    }

    public static void setMode(Context context, int mode) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
                .edit().putInt(KEY_MODE, mode).apply();
    }
}
