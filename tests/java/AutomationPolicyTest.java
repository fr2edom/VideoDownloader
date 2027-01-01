package ru.home.video;

public final class AutomationPolicyTest {
    private static int passed;
    private static void expect(String name, Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError(name + ": " + actual);
        passed++;
    }

    public static void main(String[] args) {
        // Exhaustive truth-table test of both switches and both observations.
        for (int mask=0;mask<16;mask++) {
            boolean wifiOnly=(mask&1)!=0, powerOnly=(mask&2)!=0;
            boolean wifi=(mask&4)!=0, powered=(mask&8)!=0;
            String expected="";
            if (wifiOnly&&!wifi) expected=powerOnly&&!powered?AutomationPolicy.WAIT_BOTH:AutomationPolicy.WAIT_WIFI;
            else if (powerOnly&&!powered) expected=AutomationPolicy.WAIT_POWER;
            String result=AutomationPolicy.waiting(wifiOnly,powerOnly,wifi,powered);
            expect("rule combination "+mask, expected,result);
            expect("reason recognized "+mask,!expected.isEmpty(),AutomationPolicy.isWait(result));
            for (int gates=0;gates<4;gates++) {
                boolean allow=(gates&1)!=0, network=(gates&2)!=0;
                expect("admission "+mask+"/"+gates,allow&&network&&expected.isEmpty(),AutomationPolicy.canAdmit(allow,network,result));
            }
        }
        expect("Wi-Fi only",true,AutomationPolicy.wifiAllowed(true,false));
        expect("cellular",false,AutomationPolicy.wifiAllowed(false,true));
        expect("ambiguous multi-transport",false,AutomationPolicy.wifiAllowed(true,true));
        expect("unknown or VPN-only transport",false,AutomationPolicy.wifiAllowed(false,false));
        expect("network wait is separate",false,AutomationPolicy.isWait("Ожидание сети"));
        System.out.println("Automation policy tests: "+passed+"/101");
    }
}
