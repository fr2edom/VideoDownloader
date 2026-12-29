package ru.home.video;

import java.util.*;

/** Device-independent media library filtering, sorting, naming and size accounting. */
final class LibraryPolicy {
 private LibraryPolicy(){}
 static final int UNKNOWN=0,AVAILABLE=1,UNAVAILABLE=2;
 static final int ALL=0,FAVORITES=1,READABLE=2,MISSING=3;
 static final int NEWEST=0,OLDEST=1,TITLE_ASC=2,TITLE_DESC=3,SIZE_DESC=4,SIZE_ASC=5;
 static final int MAX_CATEGORY_LENGTH=48;
 static String fold(String value){return value==null?"":value.toLowerCase(Locale.ROOT);}
 static String categoryName(String raw){
  String name=raw==null?"":raw.trim();
  if(name.isEmpty()||name.length()>MAX_CATEGORY_LENGTH||fold(name).equals("без категории")||fold(name).equals("все категории"))
   throw new IllegalArgumentException("Введите название категории (1–48 символов)");
  for(int i=0;i<name.length();i++)if(Character.isISOControl(name.charAt(i)))throw new IllegalArgumentException("Недопустимый символ");
  return name;
 }
 static boolean sameCategory(String a,String b){return fold(a).equals(fold(b));}
 static boolean hasCategory(Collection<String> names,String candidate){for(String name:names)if(sameCategory(name,candidate))return true;return false;}
 static final class Item {
  final String id,uri,title,category,source;final long date,recordedBytes,actualBytes;
  final boolean favorite;final int state;
  Item(String id,String uri,String title,String category,String source,long date,long recordedBytes,boolean favorite,int state,long actualBytes){
   this.id=id;this.uri=uri;this.title=title;this.category=category;this.source=source;this.date=date;this.recordedBytes=Math.max(0,recordedBytes);this.favorite=favorite;this.state=state;this.actualBytes=actualBytes;
  }
  long sortBytes(){return state==AVAILABLE&&actualBytes>=0?actualBytes:recordedBytes;}
 }
 static List<Item> select(List<Item> items,String query,int filter,String category,int sort){
  String needle=fold(query).trim();ArrayList<Item> out=new ArrayList<>();
  for(Item i:items){
   if(filter==FAVORITES&&!i.favorite||filter==READABLE&&i.state!=AVAILABLE||filter==MISSING&&i.state!=UNAVAILABLE)continue;
   if(category!=null&&!sameCategory(category,i.category))continue;
   if(!needle.isEmpty()&&!fold(i.title).contains(needle)&&!fold(i.category).contains(needle)&&!fold(i.source).contains(needle))continue;
   out.add(i);
  }
  Comparator<Item> newest=Comparator.comparingLong((Item i)->i.date).reversed().thenComparing(i->i.id);
  Comparator<Item> comparator;
  switch(sort){
   case OLDEST: comparator=Comparator.comparingLong((Item i)->i.date).thenComparing(i->i.id);break;
   case TITLE_ASC: comparator=Comparator.comparing((Item i)->fold(i.title)).thenComparing(newest);break;
   case TITLE_DESC: comparator=Comparator.comparing((Item i)->fold(i.title)).reversed().thenComparing(newest);break;
   case SIZE_DESC: comparator=Comparator.comparingLong(Item::sortBytes).reversed().thenComparing(newest);break;
   case SIZE_ASC: comparator=Comparator.comparingLong(Item::sortBytes).thenComparing(newest);break;
   default: comparator=newest;
  }
  out.sort(comparator);return out;
 }
 static long add(long a,long b){return b>Long.MAX_VALUE-a?Long.MAX_VALUE:a+b;}
 static final class Totals {
  int count,available,unavailable,unknown,favorites,unknownSize;long recordedBytes,availableBytes;
 }
 static Totals totals(List<Item> items){
  Totals t=new Totals();Map<String,Long> sizes=new HashMap<>();
  for(Item i:items){
   t.count++;t.recordedBytes=add(t.recordedBytes,i.recordedBytes);if(i.favorite)t.favorites++;
   if(i.state==AVAILABLE){
    t.available++;
    if(i.actualBytes<0)t.unknownSize++;
    else if(i.actualBytes>=0&&!i.uri.isEmpty())sizes.merge(i.uri,i.actualBytes,Math::max);
   }else if(i.state==UNAVAILABLE)t.unavailable++;else t.unknown++;
  }
  for(long bytes:sizes.values())t.availableBytes=add(t.availableBytes,bytes);
  return t;
 }
}
