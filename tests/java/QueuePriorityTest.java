package ru.home.video;

public final class QueuePriorityTest {
    private static int passed;
    private static void expect(String name, int expected, int actual) {
        if (expected != actual) throw new AssertionError(name + ": expected " + expected + ", got " + actual);
        passed++;
        System.out.println("PASS: " + name);
    }
    public static void main(String[] args) {
        expect("empty queue", -1, QueuePriority.next(new int[]{}, new boolean[]{}));
        expect("high beats normal and low", 2, QueuePriority.next(new int[]{1,0,2}, new boolean[]{false,false,false}));
        expect("equal priority preserves manual order", 0, QueuePriority.next(new int[]{2,2,1}, new boolean[]{false,false,false}));
        expect("held high is skipped", 1, QueuePriority.next(new int[]{2,1,0}, new boolean[]{true,false,false}));
        expect("all held means no work", -1, QueuePriority.next(new int[]{2,1}, new boolean[]{true,true}));
        expect("low is still runnable", 0, QueuePriority.next(new int[]{0}, new boolean[]{false}));
        expect("unknown value is normal", 1, QueuePriority.normalize(99));
        expect("invalid negative value is normal", 1, QueuePriority.normalize(-1));
        expect("invalid value cannot beat high", 1, QueuePriority.next(new int[]{99,2}, new boolean[]{false,false}));
        System.out.println("Queue priority tests: " + passed + "/9");
    }
}
