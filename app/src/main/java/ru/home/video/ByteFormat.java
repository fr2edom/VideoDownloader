package ru.home.video;
import java.util.Locale;
final class ByteFormat {
 private static final String[] UNITS={"Б","КБ","МБ","ГБ","ТБ","ПБ","ЭБ"};
 static String size(double bytes){
  if(!Double.isFinite(bytes)||bytes<0)return "Нет данных";
  int u=0;while(bytes>=1024&&u<UNITS.length-1){bytes/=1024;u++;}
  // Do not display 1024.00 at a rounding boundary.
  if(u>0&&u<UNITS.length-1&&Math.round(bytes*100)>=102400){bytes/=1024;u++;}
  return String.format(Locale.US,u==0?"%.0f %s":"%.2f %s",bytes,UNITS[u]);
 }
 static String rate(double bytes){return size(bytes)+"/с";}
 static String limit(int kib){return kib==0?"Без ограничений":rate(kib*1024.0);}
 static String kind(String kind,long bytes){return bytes<=0?"unknown":"exact".equals(kind)?"exact":"estimate";}
 static String selectionSize(long bytes,String kind){
  return bytes<=0?"Размер неизвестен":("exact".equals(kind)?"":"≈ ")+size(bytes);
 }
 static String label(String label,long size){return label(label,size,"estimate").replace(" · ≈ "," · ~");}
 static String label(String label,long size,String kind){
  String base=label.replaceFirst(" · (?:[~≈] ?)?[0-9]+(?:[.,][0-9]+)? (?:Б|КБ|МБ|ГБ|ТБ|ПБ|ЭБ)$","").replaceFirst(" · Размер неизвестен$","");
  // The legacy overload keeps the existing "~" marker; new labels use a
  // consistent user-facing estimate symbol through the explicit kind overload.
  return base+" · "+selectionSize(size,kind);
 }
}
