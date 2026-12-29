package ru.home.video;

/** Bounded, message-free stack trace for local diagnostics. */
final class CrashReport {
    static final int MAX_CHARS = 16000;
    private CrashReport() {}

    // Frame names are normally Java identifiers. Strip unusual/path characters and cap length.
    private static String safeName(String name) {
        if (name == null) return "?";
        StringBuilder safe = new StringBuilder();
        for (int i = 0; i < name.length() && i < 160; i++) {
            char c = name.charAt(i);
            safe.append(Character.isLetterOrDigit(c) || c == '.' || c == '_' || c == '$'
                    || c == '<' || c == '>' || c == '-' ? c : '?');
        }
        return safe.toString();
    }

    static String format(Throwable error, boolean mainThread) {
        StringBuilder result = new StringBuilder(2048);
        result.append("thread=").append(mainThread ? "main" : "background").append('\n');
        Throwable current = error;
        for (int depth = 0; current != null && depth < 3 && result.length() < MAX_CHARS; depth++) {
            result.append(depth == 0 ? "exception=" : "caused by=").append(safeName(current.getClass().getName())).append('\n');
            StackTraceElement[] frames = current.getStackTrace();
            for (int i = 0; i < Math.min(frames.length, 32) && result.length() < MAX_CHARS; i++) {
                StackTraceElement frame = frames[i];
                result.append("  at ").append(safeName(frame.getClassName())).append('.')
                        .append(safeName(frame.getMethodName())).append(':').append(frame.getLineNumber()).append('\n');
            }
            if (frames.length > 32) result.append("  [frames truncated]\n");
            Throwable next = current.getCause();
            if (next == current) break;
            current = next;
        }
        if (result.length() > MAX_CHARS) result.setLength(MAX_CHARS);
        return result.toString();
    }
}
