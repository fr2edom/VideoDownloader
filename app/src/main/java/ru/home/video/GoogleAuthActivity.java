package ru.home.video;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.auth.api.identity.RevokeAccessRequest;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.Scope;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.URL;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;

/**
 * Independent official OAuth test. Does not pass tokens or API data to the downloader.
 * No accounts, tokens, channel names or raw failures are persisted or logged.
 */
public final class GoogleAuthActivity extends Activity {
    private static final int PICK_AUTH = 710, PICK_REVOKE = 711, CONSENT = 712;
    private static final int IDLE = 0, PICKING = 1, GRANTING = 2, CONSENTING = 3, CHECKING = 4, REVOKING = 5;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int generation, phase = IDLE;
    private long started;
    private Thread worker;
    private TextView status;
    private Button signIn, revoke;
    private boolean destroyed;
    private final List<Scope> scopes = Collections.singletonList(new Scope(GoogleAuthPolicy.SCOPE));

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        // Keep scrollbars disabled for programmatic screens on affected Android builds.
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(16), dp(16), dp(16));
        body.setBackgroundColor(0xff181818);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        body.addView(label("Системный аккаунт Google", 24, 0xffeeeeee));
        body.addView(label("Эксперимент 2 · только официальный YouTube Data API", 15, 0xff9acd50));
        body.addView(label("Выберите аккаунт на устройстве и разрешите чтение данных собственного канала. Пароль, cookies и токен не сохраняются приложением. Авторизация не передаётся yt-dlp и не запускает скачивание.", 15, 0xffc4c4c4));
        status = label("Готово к проверке. Для входа требуется настроенный OAuth-клиент VidLode в Google Cloud.", 16, 0xffeeeeee);
        status.setPadding(dp(12), dp(12), dp(12), dp(12));
        status.setBackground(round(0xff282828));
        body.addView(status);
        signIn = button("Войти через Google и проверить", true);
        signIn.setOnClickListener(v -> choose(false));
        body.addView(signIn, margins());
        revoke = button("Отозвать доступ VidLode", false);
        revoke.setOnClickListener(v -> new android.app.AlertDialog.Builder(this)
                .setTitle("Отозвать доступ?")
                .setMessage("Выберите тот же аккаунт. Приложение запросит отзыв всех выданных ему разрешений Google. Аккаунт с телефона не удаляется.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Продолжить", (dialog, which) -> choose(true)).show());
        body.addView(revoke, margins());
        Button back = button("Назад", false);
        back.setOnClickListener(v -> finish());
        body.addView(back, margins());
        setContentView(scroll);
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private GradientDrawable round(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(14)); return d;
    }
    private TextView label(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setPadding(0, dp(8), 0, dp(8)); return t;
    }
    private LinearLayout.LayoutParams margins() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(12); return p;
    }
    private Button button(String text, boolean primary) {
        Button b = new Button(this); b.setAllCaps(false); b.setText(text); b.setTextSize(15);
        b.setMinHeight(dp(52)); b.setGravity(Gravity.CENTER);
        b.setBackground(round(primary ? 0xff80b82d : 0xff303030));
        b.setTextColor(primary ? 0xff181818 : Color.WHITE); return b;
    }
    private boolean owns(int id) { return !destroyed && !isFinishing() && id == generation && phase != IDLE; }
    private void state(int next, String message) {
        phase = next;
        status.setText(message);
        signIn.setEnabled(next == IDLE); revoke.setEnabled(next == IDLE);
    }
    private void log(String outcome, int code) {
        // Only fixed outcome strings and numeric status/time, never account or exception text.
        DownloadService.logState(this, "google_auth02 outcome=" + outcome + " code=" + code
                + " elapsedMs=" + Math.max(0, SystemClock.elapsedRealtime() - started));
    }
    private void complete(int id, String outcome, int code, String message) {
        if (!owns(id)) return;
        log(outcome, code);
        handler.removeCallbacksAndMessages(null);
        generation++;
        if (worker != null) { worker.interrupt(); worker = null; }
        state(IDLE, message);
    }
    private void watchdog(int id, int expected, int delay, String message) {
        handler.postDelayed(() -> {
            if (owns(id) && phase == expected) complete(id, "timeout", 0, message);
        }, delay);
    }

    private void choose(boolean remove) {
        if (phase != IDLE) return;
        started = SystemClock.elapsedRealtime();
        int id = ++generation;
        state(PICKING, "Выбор аккаунта Google…");
        try {
            int availability = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this);
            if (availability != 0) {
                complete(id, "play_services_unavailable", availability, "Google Play Services недоступны. Код: " + availability);
                return;
            }
            Intent picker = AccountManager.newChooseAccountIntent(null, null, new String[]{"com.google"}, null, null, null, null);
            startActivityForResult(picker, remove ? PICK_REVOKE : PICK_AUTH);
        } catch (RuntimeException e) {
            complete(id, "account_picker_unavailable", 0, "Не удалось открыть системный выбор аккаунта.");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        int id = generation;
        if (!owns(id)) return;
        if ((requestCode == PICK_AUTH || requestCode == PICK_REVOKE) && phase == PICKING) {
            if (resultCode != RESULT_OK || data == null) {
                complete(id, "account_cancelled", 0, "Выбор аккаунта отменён."); return;
            }
            String name = data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME);
            String type = data.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE);
            if (name == null || name.trim().isEmpty() || !"com.google".equals(type)) {
                complete(id, "invalid_account", 0, "Аккаунт Google не выбран."); return;
            }
            Account account = new Account(name, type);
            if (requestCode == PICK_REVOKE) revoke(id, account); else authorize(id, account);
        } else if (requestCode == CONSENT && phase == CONSENTING) {
            if (resultCode != RESULT_OK || data == null) {
                complete(id, "consent_cancelled", 0, "Предоставление доступа отменено."); return;
            }
            try {
                checkAuthorization(id, Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data));
            } catch (Exception e) { authFailure(id, e, false); }
        }
    }

    private void authorize(int id, Account account) {
        state(GRANTING, "Запрос разрешения Google…");
        watchdog(id, GRANTING, 20000, "Google не ответил на запрос авторизации. Повторите вручную.");
        try {
            AuthorizationRequest request = AuthorizationRequest.builder()
                    .setAccount(account)
                    .setRequestedScopes(scopes)
                    .build();
            Identity.getAuthorizationClient(this).authorize(request)
                .addOnSuccessListener(result -> {
                    if (!owns(id) || phase != GRANTING) return;
                    try {
                        if (result.hasResolution()) {
                            PendingIntent pending = result.getPendingIntent();
                            if (pending == null) {
                                complete(id, "consent_unavailable", 0, "Google не предоставил окно подтверждения."); return;
                            }
                            handler.removeCallbacksAndMessages(null);
                            state(CONSENTING, "Ожидается подтверждение в Google…");
                            startIntentSenderForResult(pending.getIntentSender(), CONSENT, null, 0, 0, 0);
                        } else checkAuthorization(id, result);
                    } catch (Exception e) { authFailure(id, e, false); }
                })
                .addOnFailureListener(e -> authFailure(id, e, false));
        } catch (RuntimeException e) { authFailure(id, e, false); }
    }

    private void authFailure(int id, Exception failure, boolean revoking) {
        if (!owns(id)) return;
        int code = failure instanceof ApiException ? ((ApiException) failure).getStatusCode() : 0;
        complete(id, revoking ? "revoke_failed" : "google_authorization_failed", code,
            (revoking ? "Не удалось подтвердить отзыв доступа." : "Google не предоставил разрешение.") +
            " Код: " + code + (revoking ? "\nРазрешения можно отозвать также в настройках аккаунта Google."
            : "\nПроверьте настройку OAuth-клиента, сертификата APK и тестового пользователя в Google Cloud."));
    }
    private void checkAuthorization(int id, AuthorizationResult result) {
        if (!owns(id)) return;
        if (result == null || !GoogleAuthPolicy.hasScope(result.getGrantedScopes())) {
            complete(id, "scope_denied", 0, "Разрешение на чтение YouTube не предоставлено."); return;
        }
        String token = result.getAccessToken();
        if (token == null || token.trim().isEmpty() || token.indexOf('\r') >= 0 || token.indexOf('\n') >= 0) {
            complete(id, "token_unavailable", 0, "Google не вернул действительный токен доступа."); return;
        }
        handler.removeCallbacksAndMessages(null);
        log("permission_granted", 0);
        state(CHECKING, "Разрешение получено. Проверка собственного канала YouTube…");
        watchdog(id, CHECKING, 20000, "Разрешение получено, но API не ответил за отведённое время.");
        worker = new Thread(() -> checkChannel(id, token), "google-auth02-readonly");
        worker.start();
    }

    private void checkChannel(int id, String token) {
        HttpsURLConnection connection = null;
        String outcome = "api_error", message = "Ошибка проверки YouTube API.";
        int code = 0;
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(16);
            connection = (HttpsURLConnection) new URL(GoogleAuthPolicy.ENDPOINT).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(GoogleAuthPolicy.TIMEOUT_MS);
            connection.setReadTimeout(GoogleAuthPolicy.TIMEOUT_MS);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Accept", "application/json");
            code = connection.getResponseCode();
            outcome = GoogleAuthPolicy.httpOutcome(code);
            if (code == 200) {
                try (InputStream input = connection.getInputStream()) {
                    JSONObject response = new JSONObject(new String(GoogleAuthPolicy.readBounded(input, deadline), StandardCharsets.UTF_8));
                    JSONArray channels = response.optJSONArray("items");
                    if (channels == null) {
                        outcome = "invalid_api_response";
                        message = "Разрешение Google получено, но API вернул неожиданный ответ.";
                    } else if (channels.length() == 0) {
                        outcome = "api_ok_no_channel";
                        message = "Авторизация подтверждена: API принял токен. У выбранного аккаунта нет доступного канала YouTube.";
                    } else {
                        StringBuilder titles = new StringBuilder();
                        for (int i = 0; i < Math.min(5, channels.length()); i++) {
                            JSONObject item = channels.optJSONObject(i);
                            JSONObject snippet = item == null ? null : item.optJSONObject("snippet");
                            String title = snippet == null ? "" : GoogleAuthPolicy.safeTitle(snippet.optString("title", ""));
                            if (!title.isEmpty()) titles.append("\n• ").append(title);
                        }
                        outcome = "api_ok_channel";
                        message = "Авторизация подтверждена. Получен ответ о собственном канале YouTube." + titles;
                    }
                }
            } else {
                message = "Разрешение Google получено, но YouTube API не подтвердил доступ. HTTP " + code + ".";
                if (code == 403) message += "\nПроверьте, включён ли YouTube Data API v3 и разрешён ли доступ аккаунта.";
                if (code == 401) message += "\nТокен отклонён. Повторите авторизацию вручную.";
            }
        } catch (SocketTimeoutException e) {
            outcome = "api_timeout"; message = "Разрешение Google получено, но истекло время ожидания API.";
        } catch (UnknownHostException e) {
            outcome = "api_dns"; message = "Разрешение Google получено, но DNS не смог разрешить адрес API.";
        } catch (Exception e) {
            outcome = "api_error"; message = "Не удалось завершить проверку YouTube API.";
        } finally {
            if (connection != null) connection.disconnect();
        }
        String result = outcome, detail = message;
        int http = code;
        runOnUiThread(() -> complete(id, result, http, detail + "\nСкачивание и авторизация yt-dlp этим тестом не проверяются."));
    }

    private void revoke(int id, Account account) {
        state(REVOKING, "Отзыв разрешения Google…");
        watchdog(id, REVOKING, 20000, "Google не подтвердил отзыв доступа вовремя. Проверьте разрешения в аккаунте Google.");
        try {
            RevokeAccessRequest request = RevokeAccessRequest.builder().setAccount(account).setScopes(scopes).build();
            Identity.getAuthorizationClient(this).revokeAccess(request)
                .addOnSuccessListener(ignored -> complete(id, "revoke_ok", 0, "Google подтвердил отзыв разрешений VidLode. Аккаунт не удалён с телефона."))
                .addOnFailureListener(e -> authFailure(id, e, true));
        } catch (RuntimeException e) { authFailure(id, e, true); }
    }

    @Override protected void onDestroy() {
        destroyed = true; generation++;
        handler.removeCallbacksAndMessages(null);
        if (worker != null) { worker.interrupt(); worker = null; }
        super.onDestroy();
    }
}
