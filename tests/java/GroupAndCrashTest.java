package ru.home.video;

import java.util.*;

public final class GroupAndCrashTest {
    private static int passed;
    private static void check(String label, boolean condition) {
        if (!condition) throw new AssertionError(label);
        passed++;
    }

    public static void main(String[] args) {
        GroupSelection empty = new GroupSelection(Collections.emptyList());
        empty.selectAll();
        check("empty selection", empty.count() == 0 && empty.total() == 0);
        GroupSelection selection = new GroupSelection(Arrays.asList("a", "b", "c", "a"));
        check("stable unique candidates", selection.total() == 3 && selection.count() == 0);
        selection.set("a", true);
        check("select individual", selection.contains("a") && selection.count() == 1);
        selection.set("b", true);
        check("independent identical-title job IDs", selection.contains("b") && selection.count() == 2);
        selection.set("a", true);
        check("repeated binding idempotent", selection.count() == 2);
        selection.set("unknown", true);
        check("unknown cannot be selected", !selection.contains("unknown") && selection.count() == 2);
        selection.set("a", false);
        check("deselect individual", !selection.contains("a") && selection.count() == 1);
        selection.selectAll();
        check("select all", selection.count() == 3);
        Set<String> snapshot = selection.snapshot();
        selection.clear();
        check("clear all", selection.count() == 0);
        check("snapshot independent", snapshot.size() == 3);
        check("active/deleted filtered", GroupSelection.eligible(snapshot, Arrays.asList("c", "new")).equals(Collections.singleton("c")));
        check("original unchanged", snapshot.size() == 3);
        check("no remaining jobs", GroupSelection.eligible(snapshot, Collections.emptyList()).isEmpty());
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 200; i++) many.add("task-" + i);
        GroupSelection large = new GroupSelection(many);
        large.selectAll();
        check("large queue", large.count() == 200 && large.contains("task-199"));
        large.clear();
        check("large queue cleared", large.count() == 0);

        Throwable e = new IllegalStateException("https://secret.test/token=abc", new NullPointerException("private title"));
        e.setStackTrace(new StackTraceElement[]{new StackTraceElement("android.view.View", "onDrawScrollBars", "View.java", 24162)});
        String dump = CrashReport.format(e, true);
        check("error type", dump.contains("java.lang.IllegalStateException"));
        check("main thread", dump.contains("thread=main"));
        check("frame and line", dump.contains("android.view.View.onDrawScrollBars:24162"));
        check("cause", dump.contains("caused by=java.lang.NullPointerException"));
        check("URL and message omitted", !dump.contains("secret.test") && !dump.contains("token=abc") && !dump.contains("private title"));
        check("background thread label", CrashReport.format(e, false).contains("thread=background"));
        StackTraceElement[] frames = new StackTraceElement[100];
        Arrays.fill(frames, new StackTraceElement("Example", "run", "/private/file", 1));
        e.setStackTrace(frames);
        dump = CrashReport.format(e, true);
        check("frame limit", dump.contains("[frames truncated]") && dump.split("Example.run:1", -1).length == 33);
        check("file path omitted", !dump.contains("/private/file"));
        Throwable root = new Exception("root"); Throwable chain = root;
        for (int i = 0; i < 10; i++) chain = new RuntimeException("level" + i, chain);
        check("cause limit", CrashReport.format(chain, false).split("caused by=", -1).length == 3);
        Arrays.fill(frames, new StackTraceElement("A".repeat(300), "B".repeat(300), "private", 15));
        chain.setStackTrace(frames); chain.getCause().setStackTrace(frames);
        check("report limit", CrashReport.format(chain, true).length() <= CrashReport.MAX_CHARS);
        System.out.println("Group/crash policy: " + passed + " checks passed");
    }
}
