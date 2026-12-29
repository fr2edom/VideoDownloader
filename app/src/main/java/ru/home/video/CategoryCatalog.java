package ru.home.video;

import java.util.*;

/** Stable category identities for queued and active tasks, independent of display names. */
final class CategoryCatalog {
 private final LinkedHashMap<String,String> names=new LinkedHashMap<>();
 private String selected="";
 CategoryCatalog(){}
 CategoryCatalog(Map<String,String> saved,String last){
  for(Map.Entry<String,String> e:saved.entrySet()){
   if(e.getKey()==null||e.getKey().isEmpty()||e.getValue()==null||e.getValue().isEmpty()||!idForName(e.getValue()).isEmpty())
    throw new IllegalArgumentException("Некорректный каталог категорий");
   names.put(e.getKey(),e.getValue());
  }
  selected=resolve(last);
 }
 Map<String,String> entries(){return new LinkedHashMap<>(names);}
 ArrayList<String> names(){return new ArrayList<>(names.values());}
 String resolve(String id){return id!=null&&names.containsKey(id)?id:"";}
 String name(String id){return names.getOrDefault(resolve(id),"");}
 String idForName(String name){for(Map.Entry<String,String> e:names.entrySet())if(LibraryPolicy.sameCategory(e.getValue(),name))return e.getKey();return "";}
 String last(){return selected;}
 void select(String id){selected=resolve(id);}
 String create(String id,String rawName){
  String name=LibraryPolicy.categoryName(rawName);
  if(id==null||id.isEmpty()||names.containsKey(id)||!idForName(name).isEmpty())throw new IllegalArgumentException("Такая категория уже существует");
  names.put(id,name);return name;
 }
 String rename(String id,String rawName){
  if(resolve(id).isEmpty())throw new IllegalArgumentException("Категория уже удалена");
  String name=LibraryPolicy.categoryName(rawName),existing=idForName(name);
  if(!existing.isEmpty()&&!existing.equals(id))throw new IllegalArgumentException("Такая категория уже существует");
  names.put(id,name);return name;
 }
 void delete(String id){names.remove(id);if(Objects.equals(selected,id))selected="";}
}
