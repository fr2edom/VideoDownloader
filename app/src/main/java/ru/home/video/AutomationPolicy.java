package ru.home.video;

/** A pure admission policy; missing evidence never satisfies an enabled rule. */
final class AutomationPolicy {
    static final String STOP = "automation";
    static final String WAIT_WIFI = "Ожидание Wi-Fi";
    static final String WAIT_POWER = "Ожидание питания";
    static final String WAIT_BOTH = "Ожидание Wi-Fi и питания";

    static boolean wifiAllowed(boolean wifi, boolean cellular) {
        return wifi && !cellular;
    }

    static String waiting(boolean wifiOnly, boolean powerOnly, boolean wifi, boolean powered) {
        boolean needWifi = wifiOnly && !wifi;
        boolean needPower = powerOnly && !powered;
        return needWifi ? (needPower ? WAIT_BOTH : WAIT_WIFI) : needPower ? WAIT_POWER : "";
    }

    static boolean isWait(String reason) {
        return WAIT_WIFI.equals(reason) || WAIT_POWER.equals(reason) || WAIT_BOTH.equals(reason) || SchedulePolicy.WAIT.equals(reason);
    }

    // User pause, per-job hold, folder block and search gates remain authoritative
    // through the scheduler's allow flag.
    static boolean canAdmit(boolean allow, boolean networkReady, String wait) {
        return allow && networkReady && wait.isEmpty();
    }

    private AutomationPolicy() {}
}
