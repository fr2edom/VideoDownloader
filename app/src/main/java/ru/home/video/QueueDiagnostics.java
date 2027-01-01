package ru.home.video;

import android.content.Context;
import android.util.Log;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Bounded, local-only diagnostic journal. Never records URLs or titles. */
final class QueueDiagnostics {
    private static final long LIMIT = 65536;
    private static final String NAME = "queue_diagnostics.txt";
    private static final String PROCESS = java.util.UUID.randomUUID().toString();
    private static final String OPEN = "openDiagnosticSession";
    static synchronized String openSession(Context context) {
        String previous=QueueStore.prefs(context).getString(OPEN,"");
        if(!previous.isEmpty())log(context,"previous service session not closed: "+previous+" (cause unknown)");
        String now=java.util.UUID.randomUUID().toString();
        if(!QueueStore.prefs(context).edit().putString(OPEN,now).commit())log(context,"session marker save failed");
        return now;
    }
    static synchronized void closeSession(Context context,String session) {
        if(session.equals(QueueStore.prefs(context).getString(OPEN,""))
                &&!QueueStore.prefs(context).edit().remove(OPEN).commit())log(context,"session marker clear failed");
    }
    private QueueDiagnostics() {}
    static synchronized void log(Context context, String event) {
        Log.i("VidLodeQueue", event);
        try {
            File file = new File(context.getFilesDir(), NAME);
            if (file.length() >= LIMIT) {
                File previous = new File(context.getFilesDir(), NAME + ".previous");
                if (previous.exists() && !previous.delete()) return;
                if (!file.renameTo(previous)) return;
            }
            try (FileOutputStream stream = new FileOutputStream(file, true)) {
                stream.write((System.currentTimeMillis() + " process="+PROCESS+" " + event + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException | SecurityException e) {
            Log.w("VidLodeQueue", "Diagnostic write failed", e);
        }
    }
    static void export(Context context, OutputStream output) throws IOException {
        byte[] snapshot = snapshot(context);
        output.write(snapshot);
    }
    private static synchronized byte[] snapshot(Context context) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write(("VidLode version="+BuildConfig.VERSION_NAME+" Android="+android.os.Build.VERSION.SDK_INT+"\n").getBytes(StandardCharsets.UTF_8));
        for (String name : new String[]{NAME + ".previous", NAME}) {
            File file = new File(context.getFilesDir(), name);
            if (!file.isFile()) continue;
            try (InputStream input = new FileInputStream(file)) {
                byte[] buffer = new byte[4096];
                int n;
                while ((n = input.read(buffer)) != -1) output.write(buffer, 0, n);
            }
        }
        CrashDiagnostics.appendLastCrash(context, output);
        output.write(("\n"+QueueWidget.diagnostics()+"\n").getBytes(StandardCharsets.UTF_8));
        return output.toByteArray();
    }
}

