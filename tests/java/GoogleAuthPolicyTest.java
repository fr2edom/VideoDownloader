package ru.home.video;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

public class GoogleAuthPolicyTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("GoogleAuthPolicy check failed");
    }
    public static void main(String[] args) throws Exception {
        check(!GoogleAuthPolicy.hasScope(null));
        check(!GoogleAuthPolicy.hasScope(Collections.emptyList()));
        check(!GoogleAuthPolicy.hasScope(Arrays.asList("https://www.googleapis.com/auth/youtube")));
        check(GoogleAuthPolicy.hasScope(Arrays.asList(GoogleAuthPolicy.SCOPE)));
        check(GoogleAuthPolicy.ENDPOINT.startsWith("https://www.googleapis.com/youtube/v3/channels?"));
        check(GoogleAuthPolicy.ENDPOINT.contains("mine=true"));
        check(!GoogleAuthPolicy.ENDPOINT.contains("access_token"));
        check(GoogleAuthPolicy.httpOutcome(200).equals("api_ok"));
        check(GoogleAuthPolicy.httpOutcome(401).equals("token_rejected"));
        check(GoogleAuthPolicy.httpOutcome(403).equals("api_forbidden"));
        check(GoogleAuthPolicy.httpOutcome(429).equals("quota_or_rate_limit"));
        check(GoogleAuthPolicy.httpOutcome(302).equals("unexpected_redirect"));
        check(GoogleAuthPolicy.httpOutcome(503).equals("api_unavailable"));
        check(GoogleAuthPolicy.httpOutcome(404).equals("api_http_error"));
        byte[] ok = new byte[GoogleAuthPolicy.RESPONSE_LIMIT];
        check(GoogleAuthPolicy.readBounded(new ByteArrayInputStream(ok), System.nanoTime() + TimeUnit.SECONDS.toNanos(2)).length == ok.length);
        try {
            GoogleAuthPolicy.readBounded(new ByteArrayInputStream(new byte[ok.length + 1]), System.nanoTime() + TimeUnit.SECONDS.toNanos(2));
            throw new AssertionError("large response accepted");
        } catch (IOException expected) {}
        try {
            GoogleAuthPolicy.readBounded(new ByteArrayInputStream(ok), System.nanoTime() - 1);
            throw new AssertionError("expired deadline accepted");
        } catch (IOException expected) {}
        check(GoogleAuthPolicy.safeTitle("abc\nxyz").equals("abc xyz"));
        check(GoogleAuthPolicy.safeTitle("x".repeat(300)).length() == 150);
        System.out.println("GoogleAuthPolicyTest passed (19 checks)");
    }
}
