package ru.home.video;

/** In-process, per-channel monotonic cooldown and one in-flight request. */
final class EngineReleaseLimiter {
 static final long COOLDOWN_MS=60000;
 private final long[] lastStart={-COOLDOWN_MS,-COOLDOWN_MS};
 private boolean running;
 synchronized boolean claim(EngineReleaseChannel channel,long now){
  if(channel==null||now<0||running||now-lastStart[channel.ordinal()]<COOLDOWN_MS)return false;
  lastStart[channel.ordinal()]=now;running=true;return true;
 }
 synchronized void release(){running=false;}
}
