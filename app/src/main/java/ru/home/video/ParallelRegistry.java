package ru.home.video;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Set;

/** Atomic ownership of both task ID and canonical partial-file directory. */
final class ParallelRegistry<T> {
 private static final class Entry<T>{final String path;final T worker;Entry(String p,T w){path=p;worker=w;}}
 private final LinkedHashMap<String,Entry<T>> entries=new LinkedHashMap<>();
 synchronized boolean reserve(String id,String path,T worker){
  if(entries.containsKey(id))return false;
  for(Entry<T> e:entries.values())if(e.path.equals(path))return false;
  entries.put(id,new Entry<>(path,worker));return true;
 }
 synchronized T get(String id){Entry<T> e=entries.get(id);return e==null?null:e.worker;}
 synchronized boolean hasPath(String path){for(Entry<T> e:entries.values())if(e.path.equals(path))return true;return false;}
 synchronized boolean release(String id,T worker){Entry<T> e=entries.get(id);if(e==null||e.worker!=worker)return false;entries.remove(id);return true;}
 synchronized int size(){return entries.size();}
 synchronized Set<String> ids(){return new HashSet<>(entries.keySet());}
 synchronized ArrayList<T> snapshot(){ArrayList<T> result=new ArrayList<>();for(Entry<T> e:entries.values())result.add(e.worker);return result;}
}
