package ru.home.video;
final class ThumbnailPolicy {
 // Sample a small grid, ignoring transparent pixels. Uniform dark/blank
 // frames are rejected; real dark scenes with visible details are retained.
 static boolean usable(int[] pixels){
  if(pixels.length==0)return false;
  int min=255,max=0,bright=0;long sum=0;
  for(int p:pixels){
   int l=(54*((p>>>16)&255)+183*((p>>>8)&255)+19*(p&255))/256;
   l=l*(p>>>24)/255;sum+=l;min=Math.min(min,l);max=Math.max(max,l);if(l>=24)bright++;
  }
  return sum>=8L*pixels.length&&bright*100L>=5L*pixels.length&&max-min>=12;
 }
 static long[] times(long durationMs){
  if(durationMs<=0)return new long[]{5_000_000,15_000_000,30_000_000};
  long us=Math.min(durationMs,Long.MAX_VALUE/1000)*1000;
  return new long[]{us/10,us/4,us/2};
 }
}
