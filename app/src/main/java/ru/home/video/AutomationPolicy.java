package ru.home.video;

/** A pure admission policy; missing evidence never satisfies an enabled rule. */
final class AutomationPolicy {
    static final String STOP = "automation";
    static final String WAIT_WIFI = "Ожидание Wi-Fi";
    static final String WAIT_POWER = "Ожидание питания";
    static final String WAIT_BOTH = "Ожидание Wi-Fi и питания";
    static final String WAIT_BATTERY = "Ожидание заряда";
    static final String WAIT_WIFI_BATTERY = "Ожидание Wi-Fi и заряда";
    static final String WAIT_POWER_BATTERY = "Ожидание питания и заряда";
    static final String WAIT_ALL = "Ожидание Wi-Fi, питания и заряда";
    static final int UNKNOWN_BATTERY = -1;
    static final int DEFAULT_MIN_BATTERY = 20;

    static boolean wifiAllowed(boolean wifi, boolean cellular) {
        return wifi && !cellular;
    }

    static int batteryPercent(int level, int scale) {
        if (scale <= 0 || level < 0 || level > scale) return UNKNOWN_BATTERY;
        return (int) (100L * level / scale);
    }

    static int minBattery(int value) {
        return value >= 1 && value <= 100 ? value : DEFAULT_MIN_BATTERY;
    }

    static boolean batteryAllowed(int minimum, int percent) {
        return percent >= minBattery(minimum) && percent <= 100;
    }

    static boolean batteryGateChanged(boolean enabled, int minimum, int before, int after) {
        return enabled && batteryAllowed(minimum, before) != batteryAllowed(minimum, after);
    }

    static String waiting(boolean wifiOnly, boolean powerOnly, boolean wifi, boolean powered) {
        return waiting(wifiOnly,powerOnly,false,DEFAULT_MIN_BATTERY,wifi,powered,UNKNOWN_BATTERY);
    }

    static String waiting(boolean wifiOnly, boolean powerOnly, boolean batteryMinimum, int minimum,
                          boolean wifi, boolean powered, int percent) {
        boolean needWifi = wifiOnly && !wifi;
        boolean needPower = powerOnly && !powered;
        boolean needBattery = batteryMinimum && !batteryAllowed(minimum,percent);
        if (needBattery) {
            return needWifi ? (needPower ? WAIT_ALL : WAIT_WIFI_BATTERY)
                            : needPower ? WAIT_POWER_BATTERY : WAIT_BATTERY;
        }
        return needWifi ? (needPower ? WAIT_BOTH : WAIT_WIFI) : needPower ? WAIT_POWER : "";
    }

    static boolean isWait(String reason) {
        return WAIT_WIFI.equals(reason) || WAIT_POWER.equals(reason) || WAIT_BOTH.equals(reason)
            || WAIT_BATTERY.equals(reason) || WAIT_WIFI_BATTERY.equals(reason)
            || WAIT_POWER_BATTERY.equals(reason) || WAIT_ALL.equals(reason) || SchedulePolicy.WAIT.equals(reason);
    }

    // User pause, per-job hold, folder block and search gates remain authoritative
    // through the scheduler's allow flag.
    static boolean canAdmit(boolean allow, boolean networkReady, String wait) {
        return allow && networkReady && wait.isEmpty();
    }

    private AutomationPolicy() {}
}
