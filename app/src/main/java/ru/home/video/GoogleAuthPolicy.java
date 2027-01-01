package ru.home.video;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.net.SocketTimeoutException;

/** Non-secret, deterministic policy for the independent read-only OAuth diagnostic. */
final class GoogleAuthPolicy {
    static final String SCOPE = "https://www.googleapis.com/auth/youtube.readonly";
    static final String ENDPOINT = "https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true&maxResults=5&fields=items(snippet(title))";
    static final int TIMEOUT_MS = 8000;
    static final int RESPONSE_LIMIT = 65536;

    static boolean hasScope(Collection<String> scopes) {
        return scopes != null && scopes.contains(SCOPE);
    }

    static String httpOutcome(int status) {
        if (status == 200) return "api_ok";
        if (status == 401) return "token_rejected";
        if (status == 403) return "api_forbidden";
        if (status == 429) return "quota_or_rate_limit";
        if (status >= 300 && status < 400) return "unexpected_redirect";
        if (status >= 500 && status < 600) return "api_unavailable";
        return "api_http_error";
    }

    static byte[] readBounded(InputStream input, long deadlineNanos) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        for (;;) {
            if (Thread.currentThread().isInterrupted() || System.nanoTime() >= deadlineNanos)
                throw new SocketTimeoutException("request stopped");
            int n = input.read(buffer);
            if (n < 0) return out.toByteArray();
            if (out.size() + n > RESPONSE_LIMIT) throw new IOException("response limit");
            out.write(buffer, 0, n);
        }
    }

    // The title is only rendered locally, never written to diagnostic logs.
    static String safeTitle(String value) {
        if (value == null) return "";
        String clean = value.replaceAll("[\\p{Cc}\\p{Cf}]", " ").trim();
        return clean.length() <= 150 ? clean : clean.substring(0, 149) + "…";
    }
}
