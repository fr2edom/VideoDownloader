package ru.home.video;

import java.time.*;

public final class SchedulePolicyTest {
    private static int passed;
    private static void expect(String name,Object expected,Object actual){
        if(!expected.equals(actual))throw new AssertionError(name+": expected "+expected+", actual "+actual);
        passed++;
    }
    private static ZonedDateTime t(String text){return ZonedDateTime.parse(text);}
    private static void check(String name,int start,int end,int days,String now,boolean allowed,String next){
        SchedulePolicy.Window w=SchedulePolicy.evaluate(true,start,end,days,t(now));
        expect(name+" allowed",allowed,w.allowed);
        expect(name+" next boundary",t(next).toInstant().toEpochMilli(),w.next);
    }
    public static void main(String[] args){
        int all=SchedulePolicy.ALL_DAYS,mon=1,fri=16;
        ZonedDateTime now=t("2027-01-04T12:00:00+03:00[Europe/Moscow]");
        SchedulePolicy.Window disabled=SchedulePolicy.evaluate(false,0,0,0,now);
        expect("disabled permits",true,disabled.allowed);expect("disabled no alarm",SchedulePolicy.NONE,disabled.next);
        for(int[] args2:new int[][]{{0,0,all},{-1,60,all},{0,1440,all},{0,60,0},{0,60,128}}){
            SchedulePolicy.Window invalid=SchedulePolicy.evaluate(true,args2[0],args2[1],args2[2],now);
            expect("invalid denied",false,invalid.allowed);expect("invalid no alarm",SchedulePolicy.NONE,invalid.next);
        }
        check("before start",540,600,all,"2027-01-04T08:59:59+03:00[Europe/Moscow]",false,"2027-01-04T09:00:00+03:00[Europe/Moscow]");
        check("start inclusive",540,600,all,"2027-01-04T09:00:00+03:00[Europe/Moscow]",true,"2027-01-04T10:00:00+03:00[Europe/Moscow]");
        check("end exclusive",540,600,all,"2027-01-04T10:00:00+03:00[Europe/Moscow]",false,"2027-01-05T09:00:00+03:00[Europe/Moscow]");
        check("only Monday",540,600,mon,"2027-01-05T09:30:00+03:00[Europe/Moscow]",false,"2027-01-11T09:00:00+03:00[Europe/Moscow]");
        check("Friday night",1380,420,fri,"2027-01-08T23:30:00+03:00[Europe/Moscow]",true,"2027-01-09T07:00:00+03:00[Europe/Moscow]");
        check("Saturday belongs to Friday window",1380,420,fri,"2027-01-09T02:00:00+03:00[Europe/Moscow]",true,"2027-01-09T07:00:00+03:00[Europe/Moscow]");
        check("Saturday after end",1380,420,fri,"2027-01-09T07:00:00+03:00[Europe/Moscow]",false,"2027-01-15T23:00:00+03:00[Europe/Moscow]");
        check("Monday before overnight",1380,420,mon,"2027-01-04T01:00:00+03:00[Europe/Moscow]",false,"2027-01-04T23:00:00+03:00[Europe/Moscow]");
        check("Sunday/Monday wrap",1380,420,64,"2027-01-04T01:00:00+03:00[Europe/Moscow]",true,"2027-01-04T07:00:00+03:00[Europe/Moscow]");
        check("spring gap shifted",150,240,64,"2026-03-29T03:00:00+02:00[Europe/Berlin]",false,"2026-03-29T03:30:00+02:00[Europe/Berlin]");
        check("autumn repeated hour",90,150,64,"2026-10-25T02:15:00+01:00[Europe/Berlin]",true,"2026-10-25T02:30:00+01:00[Europe/Berlin]");
        for(DayOfWeek day:DayOfWeek.values())expect("day bit "+day,1<<(day.getValue()-1),SchedulePolicy.dayBit(day));
        expect("wait recognized",true,AutomationPolicy.isWait(SchedulePolicy.WAIT));
        expect("schedule denies even if network/power available",false,AutomationPolicy.canAdmit(true,true,SchedulePolicy.WAIT));
        expect("manual pause remains",false,AutomationPolicy.canAdmit(false,true,""));
        System.out.println("Schedule policy tests: "+passed+"/"+passed);
    }
}
