package ru.home.video;

/** Priority policy independent of Android storage and UI. */
final class QueuePriority {
    static final int LOW = 0, NORMAL = 1, HIGH = 2;
    private QueuePriority() {}
    static int normalize(int value) {
        return value == LOW || value == HIGH ? value : NORMAL;
    }
    static String label(int value) {
        switch (normalize(value)) {
            case LOW: return "Низкий";
            case HIGH: return "Высокий";
            default: return "Обычный";
        }
    }
    static int next(int[] priorities, boolean[] held) {
        if (priorities.length != held.length) throw new IllegalArgumentException("Queue length mismatch");
        int selected = -1, best = -1;
        for (int i = 0; i < priorities.length; i++) {
            if (held[i]) continue;
            int value = normalize(priorities[i]);
            if (value > best) { selected = i; best = value; }
        }
        return selected;
    }
}
