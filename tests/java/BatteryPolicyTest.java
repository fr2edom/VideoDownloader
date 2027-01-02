package ru.home.video;

public final class BatteryPolicyTest {
    private static int passed;
    private static void expect(String name, Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError(name + ": expected " + expected + ", got " + actual);
        passed++;
    }

    public static void main(String[] args) {
        expect("zero battery",0,AutomationPolicy.batteryPercent(0,100));
        expect("exact level",20,AutomationPolicy.batteryPercent(20,100));
        expect("non-100 scale",20,AutomationPolicy.batteryPercent(2,10));
        expect("round down",33,AutomationPolicy.batteryPercent(1,3));
        expect("full",100,AutomationPolicy.batteryPercent(7,7));
        expect("no overflow",100,AutomationPolicy.batteryPercent(Integer.MAX_VALUE,Integer.MAX_VALUE));
        expect("negative level",-1,AutomationPolicy.batteryPercent(-1,100));
        expect("zero scale",-1,AutomationPolicy.batteryPercent(1,0));
        expect("negative scale",-1,AutomationPolicy.batteryPercent(1,-1));
        expect("invalid level",-1,AutomationPolicy.batteryPercent(101,100));
        expect("min valid",1,AutomationPolicy.minBattery(1));
        expect("max valid",100,AutomationPolicy.minBattery(100));
        expect("invalid min default",20,AutomationPolicy.minBattery(0));
        expect("invalid max default",20,AutomationPolicy.minBattery(101));
        expect("boundary below",false,AutomationPolicy.batteryAllowed(20,19));
        expect("boundary equal",true,AutomationPolicy.batteryAllowed(20,20));
        expect("boundary above",true,AutomationPolicy.batteryAllowed(20,21));
        expect("unknown battery",false,AutomationPolicy.batteryAllowed(20,-1));
        expect("invalid percentage",false,AutomationPolicy.batteryAllowed(20,101));
        expect("full threshold",true,AutomationPolicy.batteryAllowed(100,100));
        expect("full not met",false,AutomationPolicy.batteryAllowed(100,99));
        expect("disabled crossing",false,AutomationPolicy.batteryGateChanged(false,20,19,20));
        expect("crossing up",true,AutomationPolicy.batteryGateChanged(true,20,19,20));
        expect("crossing down",true,AutomationPolicy.batteryGateChanged(true,20,20,19));
        expect("same side below",false,AutomationPolicy.batteryGateChanged(true,20,18,19));
        expect("same side above",false,AutomationPolicy.batteryGateChanged(true,20,20,21));
        expect("unknown to admitted",true,AutomationPolicy.batteryGateChanged(true,20,-1,20));
        expect("admitted to unknown",true,AutomationPolicy.batteryGateChanged(true,20,20,-1));
        expect("unknown to low does not change gate",false,AutomationPolicy.batteryGateChanged(true,20,-1,19));

        String[] expected={"",AutomationPolicy.WAIT_WIFI,AutomationPolicy.WAIT_POWER,AutomationPolicy.WAIT_BOTH,
            AutomationPolicy.WAIT_BATTERY,AutomationPolicy.WAIT_WIFI_BATTERY,AutomationPolicy.WAIT_POWER_BATTERY,AutomationPolicy.WAIT_ALL};
        for(int switches=0;switches<8;switches++) {
            for(int observations=0;observations<8;observations++) {
                boolean wifi=(observations&1)!=0,powered=(observations&2)!=0;
                int percent=(observations&4)!=0?20:19;
                int blocked=switches&(~observations&7);
                String actual=AutomationPolicy.waiting((switches&1)!=0,(switches&2)!=0,(switches&4)!=0,20,wifi,powered,percent);
                expect("all conditions "+switches+"/"+observations,expected[blocked],actual);
                expect("recognize wait "+blocked,blocked!=0,AutomationPolicy.isWait(actual));
                for(int gates=0;gates<4;gates++){
                    boolean allow=(gates&1)!=0,network=(gates&2)!=0;
                    expect("scheduler "+switches+"/"+observations+"/"+gates,allow&&network&&blocked==0,
                        AutomationPolicy.canAdmit(allow,network,actual));
                }
            }
        }
        expect("charging never bypasses minimum",AutomationPolicy.WAIT_BATTERY,
            AutomationPolicy.waiting(false,false,true,20,true,true,19));
        expect("unknown fails enabled rule",AutomationPolicy.WAIT_BATTERY,
            AutomationPolicy.waiting(false,false,true,20,true,true,-1));
        expect("unknown irrelevant when disabled","",
            AutomationPolicy.waiting(false,false,false,20,true,true,-1));
        expect("schedule recognized",true,AutomationPolicy.isWait(SchedulePolicy.WAIT));
        System.out.println("Battery threshold tests: "+passed+"/"+passed);
    }
}
