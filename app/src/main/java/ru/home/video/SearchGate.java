package ru.home.video;

/** Main-thread ownership of the queue search gate. A late old completion cannot release a newer search. */
final class SearchGate {
 static final long LINK_MS=60000, YOUTUBE_LINK_MS=30000, DRAIN_MS=15000, CLEANUP_MS=1000;
 private volatile int active=-1;
 void begin(int id){if(active!=-1)throw new IllegalStateException("search already active");active=id;}
 boolean owns(int id){return active==id;}
 boolean finish(int id){if(!owns(id))return false;active=-1;return true;}
 static long deadline(long now){return now+LINK_MS;}
 static long deadline(long now,String url){return now+("youtube".equals(SearchDiagnostics.sourceUrl(url))?YOUTUBE_LINK_MS:LINK_MS);}
 static long remaining(long deadline,long now){return Math.max(0,deadline-now);}
 static long workRemaining(long deadline,long now){return Math.max(0,remaining(deadline,now)-CLEANUP_MS);}
}
