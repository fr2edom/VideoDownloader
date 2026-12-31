package ru.home.video;

/** Presentation only: never changes format identity or the stored queue label. */
final class FormatLabel {
 static String display(String original){
  if(original==null||original.isEmpty())return "";
  String[] chunks=original.split(" · ",-1);
  if(chunks.length<3)return original;
  String last=chunks[chunks.length-1];
  boolean size=last.equals("Размер неизвестен")||last.matches("(?:[~≈] ?)?[0-9]+(?:[.,][0-9]+)? (?:Б|КБ|МБ|ГБ|ТБ|ПБ|ЭБ)");
  int end=size?chunks.length-1:chunks.length;
  StringBuilder out=new StringBuilder(chunks[0]).append(" · ").append(chunks[1]);
  if(size)out.append(" · ").append(last);
  for(int i=2;i<end;i++){
   out.append(i==2?"\n":" · ").append(readable(chunks[i]));
  }
  return out.toString();
 }
 private static String readable(String part){
  // Keep the original codec/profile token for distinguishing representations.
  return part.replaceAll("(?i)\\b(avc[13](?:\\.[0-9a-f]+)?)\\b","H.264 ($1)")
   .replaceAll("(?i)\\b((?:hev1|hvc1)(?:\\.[0-9A-Za-z.]+)?)\\b","H.265 ($1)")
   .replaceAll("(?i)\\b(mp4a\\.40(?:\\.[0-9]+)?)\\b","AAC ($1)")
   .replaceAll("(?i)\\b(vp09(?:\\.[0-9A-Za-z.]+)?)\\b","VP9 ($1)");
 }
 private FormatLabel(){}
}
