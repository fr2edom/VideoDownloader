package ru.home.video;

import android.content.Context;
import android.os.Looper;
import android.os.Process;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/** Keep the latest uncaught Java exception separately from the locked queue journal.
 * Best effort only: always delegate to the original Android crash handler.
 */
final class CrashDiagnostics {
    private static final String NAME = "last_java_crash.txt";
    private static boolean installed;
    private CrashDiagnostics() {}

    static synchronized void install(Context context) {
        if (installed) return;
        File file = new File(context.getFilesDir(), NAME);
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        AtomicBoolean writing = new AtomicBoolean();
        Thread main = Looper.getMainLooper().getThread();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                if (writing.compareAndSet(false, true)) {
                    AtomicFile target = new AtomicFile(file);
                    FileOutputStream stream = null;
                    try {
                        stream = target.startWrite();
                        String header = System.currentTimeMillis() + " uncaught Java exception"
                                + " version=" + BuildConfig.VERSION_NAME + " pid=" + Process.myPid() + "\n";
                        stream.write(header.getBytes(StandardCharsets.UTF_8));
                        stream.write(CrashReport.format(error, thread == main).getBytes(StandardCharsets.UTF_8));
                        target.finishWrite(stream);
                    } catch (Throwable ignored) {
                        if (stream != null) target.failWrite(stream);
                    }
                }
            } catch (Throwable ignored) {
                // Memory exhaustion, disk errors etc. must not suppress the OS crash handler.
            } finally {
                if (previous != null) previous.uncaughtException(thread, error);
                else { Process.killProcess(Process.myPid()); System.exit(10); }
            }
        });
        installed = true;
    }

    static void appendLastCrash(Context context, OutputStream output) throws IOException {
        File file = new File(context.getFilesDir(), NAME);
        if (!file.isFile()) return;
        output.write("\n--- Latest uncaught Java exception ---\n".getBytes(StandardCharsets.UTF_8));
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[4096];
            int remaining = 65536;
            while (remaining > 0) {
                int n = input.read(buffer, 0, Math.min(buffer.length, remaining));
                if (n < 0) break;
                output.write(buffer, 0, n);
                remaining -= n;
            }
        }
        output.write('\n');
    }
}
