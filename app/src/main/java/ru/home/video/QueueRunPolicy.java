package ru.home.video;

/** Main-looper queue decisions, independent of Android. */
final class QueueRunPolicy {
    private QueueRunPolicy() {}
    static boolean advance(boolean success, boolean individual, boolean temporary, boolean blocked, boolean paused) {
        return !blocked && !paused && (success || individual || temporary);
    }
    static boolean pauseEnabled(boolean active, boolean waitingSearch, boolean paused) {
        return (active || waitingSearch) && !paused;
    }
    static boolean stalled(boolean active, boolean cancelled, boolean publishing, long idleMs) {
        return active && !cancelled && !publishing && idleMs >= 120000;
    }
}
