package ru.home.video;

import java.time.*;

// A selected day belongs to the START of a window, including overnight windows.
final class SchedulePolicy {
    static final int ALL_DAYS=127, DEFAULT_START=23*60, DEFAULT_END=7*60;
    static final String WAIT="Ожидание расписания";
    static final long NONE=Long.MAX_VALUE;
    static final class Window {
        final boolean allowed;
        final long next;
        Window(boolean allowed,long next){this.allowed=allowed;this.next=next;}
    }
    static boolean valid(int start,int end,int days){
        return start>=0&&start<1440&&end>=0&&end<1440&&start!=end&&days>0&&(days&~ALL_DAYS)==0;
    }
    static int dayBit(DayOfWeek day){return 1<<(day.getValue()-1);}
    static Window evaluate(boolean enabled,int start,int end,int days,ZonedDateTime now){
        if(!enabled)return new Window(true,NONE);
        if(!valid(start,end,days))return new Window(false,NONE);
        Instant at=now.toInstant();
        long next=NONE;boolean allowed=false;
        ZoneId zone=now.getZone();LocalDate today=now.toLocalDate();
        // Yesterday catches windows started before midnight. Eight future
        // dates cover every weekly mask, including an upcoming DST transition.
        for(int i=-1;i<=8;i++){
            LocalDate date=today.plusDays(i);
            if((days&dayBit(date.getDayOfWeek()))==0)continue;
            Instant from=date.atTime(start/60,start%60).atZone(zone).withEarlierOffsetAtOverlap().toInstant();
            LocalDate finish=end<start?date.plusDays(1):date;
            Instant to=finish.atTime(end/60,end%60).atZone(zone).withLaterOffsetAtOverlap().toInstant();
            // The spring-forward gap may collapse a short window.
            if(!to.isAfter(from))continue;
            if(!at.isBefore(from)&&at.isBefore(to))allowed=true;
            if(from.isAfter(at))next=Math.min(next,from.toEpochMilli());
            if(to.isAfter(at))next=Math.min(next,to.toEpochMilli());
        }
        return new Window(allowed,next);
    }
    private SchedulePolicy(){}
}
