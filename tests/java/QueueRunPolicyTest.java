package ru.home.video;

public final class QueueRunPolicyTest {
    private static int passed;
    private static void expect(String name, boolean expected, boolean actual) {
        if (expected != actual) throw new AssertionError(name);
        passed++;
        System.out.println("PASS: " + name);
    }
    public static void main(String[] args) {
        expect("global pause wins over individual pause", false, QueueRunPolicy.advance(false,true,false,false,true));
        expect("global pause wins over success", false, QueueRunPolicy.advance(true,false,false,false,true));
        expect("global pause wins over search resume", false, QueueRunPolicy.advance(false,false,true,false,true));
        expect("individual pause advances if not globally paused", true, QueueRunPolicy.advance(false,true,false,false,false));
        expect("normal completion advances", true, QueueRunPolicy.advance(true,false,false,false,false));
        expect("failed job does not advance", false, QueueRunPolicy.advance(false,false,false,false,false));
        expect("folder failure blocks advance", false, QueueRunPolicy.advance(true,false,false,true,false));
        expect("cancelled worker still allows global pause", true, QueueRunPolicy.pauseEnabled(true,false,false));
        expect("pending search permits global pause", true, QueueRunPolicy.pauseEnabled(false,true,false));
        expect("global pause already requested", false, QueueRunPolicy.pauseEnabled(true,false,true));
        expect("stall after 120 seconds", true, QueueRunPolicy.stalled(true,false,false,120000));
        expect("no stall during publishing", false, QueueRunPolicy.stalled(true,false,true,120000));
        expect("no duplicate cancel", false, QueueRunPolicy.stalled(true,true,false,120000));
        expect("no early stall", false, QueueRunPolicy.stalled(true,false,false,119999));
        expect("idle never stalls", false, QueueRunPolicy.stalled(false,false,false,120000));
        System.out.println("Queue run policy tests: " + passed + "/15");
    }
}
