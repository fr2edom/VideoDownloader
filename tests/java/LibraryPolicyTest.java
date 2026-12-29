package ru.home.video;
import java.util.*;

public final class LibraryPolicyTest {
 private static int passed;
 private static void yes(String name,boolean value){if(!value)throw new AssertionError(name);passed++;}
 private static void eq(String name,long expected,long actual){yes(name+" expected="+expected+" actual="+actual,expected==actual);}
 private static LibraryPolicy.Item item(String id,String uri,String title,String category,String source,long date,long recorded,boolean favorite,int state,long actual){return new LibraryPolicy.Item(id,uri,title,category,source,date,recorded,favorite,state,actual);}
 private static String ids(List<LibraryPolicy.Item> rows){StringBuilder b=new StringBuilder();for(LibraryPolicy.Item i:rows)b.append(i.id);return b.toString();}
 private static boolean rejected(String s){try{LibraryPolicy.categoryName(s);return false;}catch(IllegalArgumentException ex){return true;}}
 public static void main(String[] args){
  List<LibraryPolicy.Item> data=Arrays.asList(
    item("a","u1","Zebra","Работа","Rutube",1,100,true,LibraryPolicy.AVAILABLE,120),
    item("b","u2","alpha","Семья","VK Видео",4,200,false,LibraryPolicy.UNAVAILABLE,-1),
    item("c","u3","Beta","","OK.ru",3,300,true,LibraryPolicy.UNKNOWN,-1),
    item("d","u1","Gamma","Работа","Rutube",2,100,false,LibraryPolicy.AVAILABLE,120),
    item("e","u4","delta","","VK Видео",5,40,false,LibraryPolicy.AVAILABLE,-1));
  yes("newest",ids(LibraryPolicy.select(data,"",0,null,0)).equals("ebcda"));
  yes("oldest",ids(LibraryPolicy.select(data,"",0,null,1)).equals("adcbe"));
  yes("title asc",ids(LibraryPolicy.select(data,"",0,null,2)).equals("bceda"));
  yes("title desc",ids(LibraryPolicy.select(data,"",0,null,3)).equals("adecb"));
  yes("size desc uses actual",ids(LibraryPolicy.select(data,"",0,null,4)).equals("cbdae"));
  yes("size asc",ids(LibraryPolicy.select(data,"",0,null,5)).equals("edabc"));
  yes("source untouched",ids(data).equals("abcde"));
  yes("favorites",ids(LibraryPolicy.select(data,"",1,null,0)).equals("ca"));
  yes("available",ids(LibraryPolicy.select(data,"",2,null,0)).equals("eda"));
  yes("missing excludes unknown",ids(LibraryPolicy.select(data,"",3,null,0)).equals("b"));
  yes("category case insensitive",ids(LibraryPolicy.select(data,"",0,"РАБОТА",0)).equals("da"));
  yes("uncategorized",ids(LibraryPolicy.select(data,"",0,"",0)).equals("ec"));
  yes("combined filter",ids(LibraryPolicy.select(data,"",1,"Работа",0)).equals("a"));
  yes("search case-insensitive",ids(LibraryPolicy.select(data," ALPHA ",0,null,0)).equals("b"));
  yes("search category",ids(LibraryPolicy.select(data,"работа",0,null,0)).equals("da"));
  yes("search source",ids(LibraryPolicy.select(data,"VK",0,null,0)).equals("eb"));
  yes("no matches",LibraryPolicy.select(data,"nonexistent",0,null,0).isEmpty());
  yes("empty list",LibraryPolicy.select(Collections.emptyList(),"",0,null,0).isEmpty());
  yes("category trimmed",LibraryPolicy.categoryName("  Работа  ").equals("Работа"));
  yes("category case collision",LibraryPolicy.hasCategory(Arrays.asList("Работа"),"работа"));
  yes("category distinct",!LibraryPolicy.hasCategory(Arrays.asList("Работа"),"Семья"));
  yes("empty category rejected",rejected(" "));
  yes("control rejected",rejected("a\nb"));
  yes("reserved category rejected",rejected("Без категории"));
  yes("reserved all rejected",rejected("Все категории"));
  yes("too long rejected",rejected("a".repeat(49)));
  yes("max length permitted",LibraryPolicy.categoryName("a".repeat(48)).length()==48);
  LibraryPolicy.Totals t=LibraryPolicy.totals(data);
  eq("record count",5,t.count);eq("favorite count",2,t.favorites);
  eq("available count",3,t.available);eq("missing count",1,t.unavailable);eq("unknown count",1,t.unknown);
  eq("recorded bytes",740,t.recordedBytes);eq("actual size deduplicated",120,t.availableBytes);eq("unknown-size count",1,t.unknownSize);
  eq("safe overflow",Long.MAX_VALUE,LibraryPolicy.add(Long.MAX_VALUE-2,10));
  eq("negative recorded size normalized",0,item("x","u","x","","",0,-1,false,0,-1).recordedBytes);
  eq("empty sum",0,LibraryPolicy.totals(Collections.emptyList()).availableBytes);
  yes("deterministic ties",ids(LibraryPolicy.select(Arrays.asList(item("b","b","a","","",5,5,false,0,-1),item("a","a","a","","",5,5,false,0,-1)),"",0,null,2)).equals("ab"));
  System.out.println("Library policy: "+passed+" checks passed");
 }
}
