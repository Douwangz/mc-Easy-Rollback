package com.easyrollback.core.i18n;

/**
 * Pure-Java helper for encoding translatable server messages with format arguments
 * so each client can render them in its own selected Minecraft language.
 */
public final class LangText {

    public static final String PREFIX = "@i18n:";
    public static final String SEP = "\u001F";

    private LangText() {
    }

    public static String of(String key, Object... args) {
        if (key == null || key.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(PREFIX).append(key);
        if (args != null) {
            for (Object arg : args) {
                sb.append(SEP).append(arg != null ? String.valueOf(arg) : "");
            }
        }
        return sb.toString();
    }

    public static boolean isEncoded(String text) {
        return text != null && text.startsWith(PREFIX);
    }

    public static String extractKey(String encoded) {
        if (!isEncoded(encoded)) {
            return encoded != null ? encoded : "";
        }
        String body = encoded.substring(PREFIX.length());
        int idx = body.indexOf(SEP);
        return idx >= 0 ? body.substring(0, idx) : body;
    }

    public static String[] extractArgs(String encoded) {
        if (!isEncoded(encoded)) {
            return new String[0];
        }
        String body = encoded.substring(PREFIX.length());
        int idx = body.indexOf(SEP);
        if (idx < 0) {
            return new String[0];
        }
        return body.substring(idx + 1).split(SEP, -1);
    }
}
