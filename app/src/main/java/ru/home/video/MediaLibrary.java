package ru.home.video;

import android.app.AlertDialog;
import android.content.ContentResolver;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

/** Media library backed by the existing history; no network requests or broad storage permissions. */
final class MediaLibrary {
 private static final String[] FILTERS={"Все медиа","Избранное","Доступные","Недоступные"};
 private static final String[] SORTS={"Сначала новые","Сначала старые","Название А–Я","Название Я–А","Размер по убыванию","Размер по возрастанию"};
 private static final int MAX_PENDING_THUMBS=6;
 private final MainActivity a;
 final LinearLayout view;
 private final ListView list;
 private final TextView empty;
 private final Button filterButton,categoryButton;
 private final Adapter adapter;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final ExecutorService scanner=worker("VidLode-library-scan"),thumbWorker=worker("VidLode-library-cover"),actions=worker("VidLode-library-action");
 private final LruCache<String,Bitmap> covers=new LruCache<String,Bitmap>((int)Math.min(8L*1024*1024,Math.max(1024*1024,Runtime.getRuntime().maxMemory()/32))){
  @Override protected int sizeOf(String key,Bitmap image){return Math.max(1,image.getAllocationByteCount());}
 };
 private final Set<String> pending=new HashSet<>(),failed=new HashSet<>();
 private final Map<String,Probe> probes=new HashMap<>();
 private final LinkedHashMap<String,Record> records=new LinkedHashMap<>();
 private volatile boolean visible=false,closed=false;
 private boolean scanning=false,scanAgain=false,observerRegistered=false,invalidHistory=false,actionPending=false;
 private ConversionPolicy.Control conversionControl;
 private AlertDialog conversionDialog;
 private int filter=0,sort=0;
 private String selectedCategory=null,raw="",query="";
 private final Runnable changed=()->scan(true);
 private final ContentObserver observer=new ContentObserver(main){
  @Override public void onChange(boolean selfChange){if(visible){main.removeCallbacks(changed);main.postDelayed(changed,1200);}}
 };
 private static ExecutorService worker(String name){
  return Executors.newSingleThreadExecutor(r->new Thread(()->{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);r.run();},name));
 }
 private static final class Probe {
  final int state;final long bytes,checkedAt;
  Probe(int state,long bytes){this.state=state;this.bytes=bytes;checkedAt=android.os.SystemClock.elapsedRealtime();}
 }
 private static final class Record {
  final JSONObject j;
  final String id,key,uri,title,category,source;
  final long date,bytes;
  final boolean favorite;
  Record(JSONObject j){
   this.j=j;id=j.optString("recordId");uri=j.optString("uri");title=j.optString("name","Видео");category=j.optString("category","");
   source=j.optBoolean("localConversion")?"Локальное преобразование":sourceName(j.optString("url"));date=j.optLong("date");bytes=Math.max(0,j.optLong("bytes"));favorite=j.optBoolean("favorite");
   key=id+"|"+date+"|"+uri;
  }
  LibraryPolicy.Item item(Probe p){return new LibraryPolicy.Item(id,uri,title,category,source,date,bytes,favorite,p==null?LibraryPolicy.UNKNOWN:p.state,p==null?-1:p.bytes);}
 }
 private static String sourceName(String url){
  try{String host=Uri.parse(url).getHost();if(host==null)return "";host=host.toLowerCase(Locale.ROOT);
   if(host.equals("vk.com")||host.endsWith(".vk.com")||host.equals("vk.ru")||host.endsWith(".vk.ru")||host.equals("vkvideo.ru")||host.endsWith(".vkvideo.ru"))return "VK Видео";
   if(host.equals("rutube.ru")||host.endsWith(".rutube.ru"))return "Rutube";
   if(host.equals("ok.ru")||host.endsWith(".ok.ru"))return "OK.ru";
   return host;
  }catch(Exception e){return "";}
 }
 MediaLibrary(MainActivity a){
  this.a=a;actions.execute(()->LocalConversion.cleanStale(a.getApplicationContext()));view=new LinearLayout(a);view.setOrientation(LinearLayout.VERTICAL);
  LinearLayout controls=new LinearLayout(a);controls.setGravity(Gravity.CENTER_VERTICAL);view.addView(controls,new LinearLayout.LayoutParams(-1,-2));
  filterButton=a.styled("Вид",R.drawable.ui_search);categoryButton=a.styled("Категории",R.drawable.ui_folder);Button refresh=a.styled("Проверить",R.drawable.ui_search);
  for(Button b:new Button[]{filterButton,categoryButton,refresh})controls.addView(b,new LinearLayout.LayoutParams(0,-2,1));
  filterButton.setSingleLine(true);filterButton.setEllipsize(android.text.TextUtils.TruncateAt.END);categoryButton.setSingleLine(true);categoryButton.setEllipsize(android.text.TextUtils.TruncateAt.END);
  filterButton.setOnClickListener(v->viewMenu());categoryButton.setOnClickListener(v->categoryMenu());refresh.setOnClickListener(v->{failed.clear();covers.evictAll();scan(true);render(true);});
  FrameLayout content=new FrameLayout(a);view.addView(content,new LinearLayout.LayoutParams(-1,0,1));
  list=new ListView(a);list.setDivider(new ColorDrawable(0xff333333));list.setDividerHeight(a.dp(1));list.setClipToPadding(false);list.setPadding(0,a.dp(4),0,a.dp(4));
  content.addView(list,new FrameLayout.LayoutParams(-1,-1));
  empty=a.text("Нет завершённых загрузок",15);empty.setGravity(Gravity.CENTER);empty.setTextColor(0xff999999);
  content.addView(empty,new FrameLayout.LayoutParams(-1,-1));adapter=new Adapter();list.setAdapter(adapter);list.setEmptyView(empty);
  filter=Math.max(0,Math.min(FILTERS.length-1,HistoryStore.prefs(a).getInt("libraryFilter",0)));
  sort=Math.max(0,Math.min(SORTS.length-1,HistoryStore.prefs(a).getInt("librarySort",0)));
  selectedCategory=HistoryStore.prefs(a).getString("libraryCategory",null);
 }
 boolean isVisible(){return visible&&!closed;}
 long cachedMemoryBytes(){return covers.size();}
 void clearCachedCovers(){covers.evictAll();failed.clear();if(visible)render(true);}
 void setVisible(boolean value){
  if(closed||visible==value)return;visible=value;
  if(value){
   try{a.getContentResolver().registerContentObserver(MediaStore.Downloads.EXTERNAL_CONTENT_URI,true,observer);observerRegistered=true;}catch(RuntimeException ignored){}
   scan(true);render(true);requestVisibleCovers();
  }else{
   main.removeCallbacks(changed);if(observerRegistered){try{a.getContentResolver().unregisterContentObserver(observer);}catch(RuntimeException ignored){}observerRegistered=false;}
  }
 }
 void close(){
  setVisible(false);closed=true;if(conversionControl!=null)conversionControl.cancel();if(conversionDialog!=null)conversionDialog.dismiss();main.removeCallbacksAndMessages(null);scanner.shutdownNow();thumbWorker.shutdownNow();actions.shutdownNow();covers.evictAll();pending.clear();failed.clear();
 }
 void refresh(String data,String q){
  if(closed)return;boolean changedRaw=!data.equals(raw),changedQuery=!q.equals(query);
  if(!changedRaw&&!changedQuery)return;
  query=q;
  if(changedRaw){
   raw=data;LinkedHashMap<String,Record> updated=new LinkedHashMap<>();invalidHistory=false;
   try{JSONArray array=new JSONArray(data);for(int i=0;i<array.length();i++){Record r=new Record(array.getJSONObject(i));updated.put(r.id,r);}}
   catch(JSONException e){invalidHistory=true;updated.clear();}
   records.clear();records.putAll(updated);
   Set<String> keys=new HashSet<>();for(Record r:records.values())keys.add(r.key);
   probes.keySet().retainAll(keys);failed.retainAll(keys);
   for(String cached:new ArrayList<>(covers.snapshot().keySet()))if(!keys.contains(cached))covers.remove(cached);
   if(selectedCategory!=null&&!selectedCategory.isEmpty()){
    try{if(!HistoryStore.categories(a).contains(selectedCategory)){selectedCategory=null;saveCategoryFilter();}}catch(RuntimeException ignored){}
   }
  }
  render(!changedQuery);
  if(changedRaw)scan(false);
 }
 private void refreshFromStore(){refresh(HistoryStore.raw(a),query);render(true);}
 private boolean current(Record r){Record present=records.get(r.id);return present!=null&&present.key.equals(r.key);}
 private Record currentByKey(String key){for(Record r:records.values())if(r.key.equals(key))return r;return null;}
 private static Uri localUri(Record r){
  Uri uri=Uri.parse(r.uri);String scheme=uri.getScheme();
  if(!"content".equals(scheme)&&!"file".equals(scheme))throw new IllegalArgumentException("Недоступный URI");
  return uri;
 }
 private Probe probe(Record r){
  try{
   Uri uri=localUri(r);ContentResolver resolver=a.getContentResolver();
   long bytes;
   try(ParcelFileDescriptor fd=resolver.openFileDescriptor(uri,"r")){
    if(fd==null)return new Probe(LibraryPolicy.UNAVAILABLE,-1);
    bytes=fd.getStatSize();if(bytes==0)return new Probe(LibraryPolicy.UNAVAILABLE,0);
   }
   if(bytes<0)try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.SIZE},null,null,null)){
    if(c!=null&&c.moveToFirst()&&!c.isNull(0))bytes=c.getLong(0);
   }catch(Exception ignored){}
   return new Probe(bytes==0?LibraryPolicy.UNAVAILABLE:LibraryPolicy.AVAILABLE,bytes);
  }catch(Exception e){return new Probe(LibraryPolicy.UNAVAILABLE,-1);}
 }
 private boolean applyProbe(Record r,Probe p){
  if(!current(r))return false;
  Probe old=probes.get(r.key);
  if(old!=null&&old.checkedAt>p.checkedAt)return false;
  boolean changed=old==null||old.state!=p.state||old.bytes!=p.bytes;
  probes.put(r.key,p);
  if(changed){covers.remove(r.key);failed.remove(r.key);}
  return changed;
 }
 void scan(boolean force){
  if(closed||!visible)return;
  if(scanning){if(force)scanAgain=true;return;}
  ArrayList<Record> work=new ArrayList<>();for(Record r:records.values())if(force||!probes.containsKey(r.key))work.add(r);
  if(work.isEmpty()){render(true);return;}scanning=true;
  scanner.execute(()->{
   Map<Record,Probe> result=new LinkedHashMap<>();
   for(Record r:work){if(!visible||closed||Thread.currentThread().isInterrupted())break;result.put(r,probe(r));}
   a.runOnUiThread(()->{
    if(closed)return;scanning=false;boolean dirty=false;
    for(Map.Entry<Record,Probe> entry:result.entrySet())dirty|=applyProbe(entry.getKey(),entry.getValue());
    if(visible){if(dirty)render(true);boolean again=scanAgain;scanAgain=false;if(again)scan(true);else if(probes.size()<records.size())scan(false);}
   });
  });
 }
 private void saveCategoryFilter(){HistoryStore.prefs(a).edit().putString("libraryCategory",selectedCategory).apply();}
 private String formatCategory(){return selectedCategory==null?"Категории":selectedCategory.isEmpty()?"Без категории":selectedCategory;}
 private void render(boolean keepPosition){
  if(!visible||closed)return;
  ArrayList<LibraryPolicy.Item> items=new ArrayList<>();
  for(Record r:records.values())items.add(r.item(probes.get(r.key)));
  List<LibraryPolicy.Item> filtered=LibraryPolicy.select(items,query,filter,selectedCategory,sort);
  ArrayList<Record> rows=new ArrayList<>();for(LibraryPolicy.Item i:filtered){Record r=records.get(i.id);if(r!=null)rows.add(r);}
  filterButton.setText(filter==LibraryPolicy.ALL?"Вид":FILTERS[filter]);categoryButton.setText(formatCategory());
  empty.setText(invalidHistory?"Ошибка чтения истории":records.isEmpty()?"Нет завершённых загрузок":"Ничего не найдено");
  LibraryPolicy.Totals t=LibraryPolicy.totals(items);
  a.queueSummary.setText("Медиа: "+t.count+" · Избранное: "+t.favorites+(rows.size()!=t.count?" · Показано: "+rows.size():"")
    +"\nДоступно: "+t.available+" · Недоступно: "+t.unavailable+(t.unknown>0?" · Проверка: "+t.unknown:"")
    +"\nРазмер доступных файлов: "+MainActivity.mb(t.availableBytes)+(t.unknownSize>0?" (без размера: "+t.unknownSize+")":"")
    +"\nПо записям: "+MainActivity.mb(t.recordedBytes));
  int first=list.getFirstVisiblePosition(),top=0;View child=list.getChildAt(0);if(child!=null)top=child.getTop();
  String anchor=first>=0&&first<adapter.rows.size()?adapter.rows.get(first).id:null;
  adapter.rows=rows;adapter.notifyDataSetChanged();
  if(keepPosition&&!rows.isEmpty()){
   int position=Math.max(0,Math.min(first,rows.size()-1));
   if(anchor!=null)for(int i=0;i<rows.size();i++)if(anchor.equals(rows.get(i).id)){position=i;break;}
   list.setSelectionFromTop(position,top);
  }else if(!rows.isEmpty())list.setSelection(0);
 }
 private String state(Probe p){return p==null?"Проверка…":p.state==LibraryPolicy.AVAILABLE?"Доступен":"Недоступен";}
 private String size(Record r,Probe p){return p!=null&&p.state==LibraryPolicy.AVAILABLE&&p.bytes>=0?MainActivity.mb(p.bytes):MainActivity.mb(r.bytes)+" (по истории)";}
 private String date(Record r){return r.date>0?new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.getDefault()).format(new Date(r.date)):"—";}
 private final class Row extends LinearLayout {
  final ImageView cover;
  final TextView title,info,star,more;
  String key="";
  Row(){
   super(MediaLibrary.this.a);setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);setPadding(a.dp(12),a.dp(8),a.dp(8),a.dp(8));setBackgroundColor(0xff191919);
   cover=new ImageView(a);cover.setBackground(a.rounded(0xff292929));cover.setContentDescription("Миниатюра медиа");addView(cover,new LinearLayout.LayoutParams(a.dp(108),a.dp(62)));
   LinearLayout body=new LinearLayout(a);body.setOrientation(VERTICAL);body.setPadding(a.dp(10),0,a.dp(4),0);addView(body,new LinearLayout.LayoutParams(0,-2,1));
   title=a.text("",15);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setTextColor(0xffeeeeee);body.addView(title);
   info=a.text("",12);info.setMaxLines(3);info.setEllipsize(android.text.TextUtils.TruncateAt.END);body.addView(info);
   LinearLayout right=new LinearLayout(a);right.setOrientation(VERTICAL);addView(right,new LinearLayout.LayoutParams(a.dp(44),-2));
   star=a.text("☆",23);star.setGravity(Gravity.CENTER);right.addView(star,new LinearLayout.LayoutParams(-1,a.dp(40)));
   more=a.text("⋮",23);more.setGravity(Gravity.CENTER);more.setContentDescription("Управление файлом");right.addView(more,new LinearLayout.LayoutParams(-1,a.dp(40)));
   star.setOnClickListener(v->{Record r=currentByKey(key);if(r!=null)toggleFavorite(r);});
   more.setOnClickListener(v->{Record r=currentByKey(key);if(r!=null)recordMenu(r);});
   setOnClickListener(v->{Record r=currentByKey(key);if(r!=null)checkAction(r,0);});
   setOnLongClickListener(v->{Record r=currentByKey(key);if(r!=null)recordMenu(r);return true;});
  }
  void bind(Record r){
   key=r.key;Probe p=probes.get(key);title.setText(r.title);title.setTextColor(p!=null&&p.state==LibraryPolicy.UNAVAILABLE?0xffef5350:0xffeeeeee);
   info.setText(size(r,p)+" · "+date(r)+"\n"+state(p)+(r.source.isEmpty()?"":" · "+r.source)+(r.category.isEmpty()?"":"\n"+r.category)+(r.j.optString("subtitle").isEmpty()?"":"\nСубтитры: "+SubtitleSpec.label(r.j.optString("subtitle"))));
   info.setTextColor(p!=null&&p.state==LibraryPolicy.UNAVAILABLE?0xffef8888:0xffaaaaaa);
   star.setText(r.favorite?"★":"☆");star.setTextColor(r.favorite?0xff80b82d:0xffaaaaaa);star.setContentDescription(r.favorite?"Убрать из избранного":"Добавить в избранное");
   bindCover(this,r);
  }
 }
 private final class Adapter extends BaseAdapter {
  ArrayList<Record> rows=new ArrayList<>();
  public int getCount(){return rows.size();}
  public Object getItem(int position){return rows.get(position);}
  public long getItemId(int position){return position;}
  public View getView(int position,View convert,ViewGroup parent){Row row=convert instanceof Row?(Row)convert:new Row();row.bind(rows.get(position));return row;}
 }
 private void bindCover(Row row,Record r){
  Probe p=probes.get(r.key);Bitmap bitmap=covers.get(r.key);
  if(bitmap!=null&&p!=null&&p.state==LibraryPolicy.AVAILABLE){row.cover.setImageTintList(null);row.cover.setScaleType(ImageView.ScaleType.CENTER_CROP);row.cover.setImageBitmap(bitmap);return;}
  row.cover.setScaleType(ImageView.ScaleType.CENTER_INSIDE);row.cover.setImageResource(R.drawable.ui_film);row.cover.setImageTintList(android.content.res.ColorStateList.valueOf(0xff777777));
  if("audio".equals(r.j.optString("mediaKind"))){row.cover.setImageResource(android.R.drawable.ic_media_play);return;}
  if(p==null||p.state!=LibraryPolicy.AVAILABLE||!visible||closed||failed.contains(r.key)||pending.contains(r.key)||pending.size()>=MAX_PENDING_THUMBS)return;
  pending.add(r.key);
  CacheManager cache=CacheManager.get(a);long token=cache.generation();
  String cacheKey=r.key+"|"+p.bytes;
  thumbWorker.execute(()->{
   boolean attempted=visible&&!closed;Bitmap loaded=attempted?cache.load(ManagedCache.MEDIA,cacheKey,token):null;
   if(loaded==null&&attempted&&cache.generation()==token){
    loaded=thumbnail(r);
    if(loaded!=null)cache.save(ManagedCache.MEDIA,cacheKey,loaded,token);
   }
   final Bitmap result=loaded;
   a.runOnUiThread(()->{
    pending.remove(r.key);if(closed)return;
    if(token!=cache.generation()){if(visible)requestVisibleCovers();return;}
    Probe now=probes.get(r.key);
    if(current(r)&&now!=null&&now.state==LibraryPolicy.AVAILABLE&&now.state==p.state&&now.bytes==p.bytes){
     if(result!=null)covers.put(r.key,result);else if(attempted&&visible)failed.add(r.key);
    }
    if(visible)requestVisibleCovers();
   });
  });
 }
 private void requestVisibleCovers(){
  if(!visible||closed)return;
  for(int i=0;i<list.getChildCount();i++){View v=list.getChildAt(i);if(v instanceof Row){Row row=(Row)v;Record r=currentByKey(row.key);if(r!=null)bindCover(row,r);}}
 }
 private static boolean usableCover(Bitmap bitmap){
  if(bitmap==null)return false;
  Bitmap sample=bitmap.getConfig()==Bitmap.Config.HARDWARE?bitmap.copy(Bitmap.Config.ARGB_8888,false):bitmap;
  if(sample==null)return false;
  try{int[] pixels=new int[144];for(int y=0;y<12;y++)for(int x=0;x<12;x++)
   pixels[y*12+x]=sample.getPixel(Math.min(sample.getWidth()-1,(2*x+1)*sample.getWidth()/24),Math.min(sample.getHeight()-1,(2*y+1)*sample.getHeight()/24));
   return ThumbnailPolicy.usable(pixels);
  }finally{if(sample!=bitmap)sample.recycle();}
 }
 private Bitmap thumbnail(Record r){
  try{
   Uri uri=localUri(r);
   try{Bitmap bitmap=a.getContentResolver().loadThumbnail(uri,new Size(256,144),null);if(usableCover(bitmap))return bitmap;if(bitmap!=null)bitmap.recycle();}catch(Exception ignored){}
   if(!visible||closed)return null;
   MediaMetadataRetriever retriever=new MediaMetadataRetriever();
   try{
    retriever.setDataSource(a,uri);long duration=0;
    try{duration=Long.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));}catch(Exception ignored){}
    for(long time:ThumbnailPolicy.times(duration)){
     if(!visible||closed)return null;
     try{Bitmap bitmap=retriever.getScaledFrameAtTime(time,MediaMetadataRetriever.OPTION_CLOSEST,256,144);if(usableCover(bitmap))return bitmap;if(bitmap!=null)bitmap.recycle();}catch(Exception ignored){}
    }
    return null;
   }finally{try{retriever.release();}catch(Exception ignored){}}
  }catch(Exception|OutOfMemoryError ignored){return null;}
 }
 private void viewMenu(){
  a.dialog().setTitle("Медиатека").setItems(new String[]{"Фильтр","Сортировка"},(d,w)->{
   if(w==0)a.dialog().setTitle("Фильтр").setSingleChoiceItems(FILTERS,filter,(q,i)->{filter=i;HistoryStore.prefs(a).edit().putInt("libraryFilter",i).apply();q.dismiss();render(false);}).setNegativeButton("Отмена",null).show();
   else a.dialog().setTitle("Сортировка").setSingleChoiceItems(SORTS,sort,(q,i)->{sort=i;HistoryStore.prefs(a).edit().putInt("librarySort",i).apply();q.dismiss();render(false);}).setNegativeButton("Отмена",null).show();
  }).setNegativeButton("Отмена",null).show();
 }
 private ArrayList<String> categories(){try{return HistoryStore.categories(a);}catch(RuntimeException e){toast("Не удалось прочитать категории");return new ArrayList<>();}}
 private void categoryMenu(){
  a.dialog().setTitle("Категории").setItems(new String[]{"Выбрать категорию","Создать категорию","Переименовать категорию","Удалить категорию"},(d,w)->{
   if(w==0)selectCategory();else if(w==1)nameDialog(null,null);else chooseCategoryForEdit(w==2);
  }).setNegativeButton("Отмена",null).show();
 }
 private void selectCategory(){
  ArrayList<String> names=categories();ArrayList<String> labels=new ArrayList<>();labels.add("Все категории");labels.add("Без категории");labels.addAll(names);
  int selected=selectedCategory==null?0:selectedCategory.isEmpty()?1:names.indexOf(selectedCategory)+2;
  a.dialog().setTitle("Фильтр по категории").setSingleChoiceItems(labels.toArray(new String[0]),selected,(d,w)->{selectedCategory=w==0?null:w==1?"":names.get(w-2);saveCategoryFilter();d.dismiss();render(false);}).setNegativeButton("Отмена",null).show();
 }
 private void chooseCategoryForEdit(boolean rename){
  ArrayList<String> names=categories();if(names.isEmpty()){toast("Нет созданных категорий");return;}
  a.dialog().setTitle(rename?"Переименовать":"Удалить категорию").setItems(names.toArray(new String[0]),(d,w)->{
   String name=names.get(w);
   if(rename)nameDialog(name,null);
   else a.dialog().setTitle("Удалить категорию?").setMessage("«"+name+"» будет удалена. Файлы и записи медиатеки останутся.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(q,x)->{
    try{HistoryStore.deleteCategory(a,name);if(name.equals(selectedCategory)){selectedCategory=null;saveCategoryFilter();}refreshFromStore();}catch(RuntimeException e){toast("Не удалось удалить категорию");}
   }).show();
  }).setNegativeButton("Отмена",null).show();
 }
 private void nameDialog(String old,Record assign){
  EditText input=new EditText(a);input.setSingleLine(true);input.setHint("Название");if(old!=null)input.setText(old);input.setSelectAllOnFocus(true);
  AlertDialog d=a.dialog().setTitle(old==null?"Создать категорию":"Переименовать категорию").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
  d.show();d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   try{
    String name=old==null?HistoryStore.createCategory(a,input.getText().toString()):HistoryStore.renameCategory(a,old,input.getText().toString());
    if(old!=null&&old.equals(selectedCategory)){selectedCategory=name;saveCategoryFilter();}
    if(assign!=null&&!HistoryStore.assignCategory(a,assign.id,name))toast("Запись больше недоступна");
    d.dismiss();refreshFromStore();
   }catch(IllegalArgumentException e){input.setError(e.getMessage());}catch(RuntimeException e){input.setError("Не удалось сохранить категорию");}
  });
 }
 private void assignCategory(Record r){
  ArrayList<String> names=categories();ArrayList<String> labels=new ArrayList<>();labels.add("Без категории");labels.addAll(names);labels.add("Создать и назначить…");
  int index=r.category.isEmpty()?0:names.indexOf(r.category)+1;
  a.dialog().setTitle("Категория файла").setSingleChoiceItems(labels.toArray(new String[0]),index,(d,w)->{
   d.dismiss();if(w==labels.size()-1){nameDialog(null,r);return;}
   try{if(!HistoryStore.assignCategory(a,r.id,w==0?"":names.get(w-1)))toast("Запись больше недоступна");refreshFromStore();}catch(RuntimeException e){toast("Не удалось изменить категорию");}
  }).setNegativeButton("Отмена",null).show();
 }
 private void toggleFavorite(Record r){try{if(!HistoryStore.toggleFavorite(a,r.id))toast("Запись больше недоступна");refreshFromStore();}catch(RuntimeException e){toast("Не удалось сохранить избранное");}}
 private void recordMenu(Record r){
  ArrayList<String> labels=new ArrayList<>(Arrays.asList("Открыть файл","Поделиться файлом","Информация о файле",r.favorite?"Убрать из избранного":"Добавить в избранное","Категория",r.j.optBoolean("localConversion")?"Информация о преобразовании":"Статистика загрузки"));
  Probe p=probes.get(r.key);boolean retry=p!=null&&p.state==LibraryPolicy.UNAVAILABLE&&!r.j.optString("url").isEmpty();
  if(p==null||p.state!=LibraryPolicy.UNAVAILABLE){labels.add("Преобразовать формат");labels.add("Перекодировать файл");}
  if(retry)labels.add("Скачать повторно");labels.add("Убрать из медиатеки");if(BundleStorage.canDelete(r.j))labels.add("Удалить видео и субтитры");
  a.dialog().setTitle("Управление файлом").setItems(labels.toArray(new String[0]),(d,w)->{
   if(!current(r)){toast("Запись изменилась");return;}
   String selected=labels.get(w);
   if("Преобразовать формат".equals(selected)){conversionOptions(r);return;}
   if("Перекодировать файл".equals(selected)){encodingOptions(r);return;}
   if("Удалить видео и субтитры".equals(selected)){deleteBundle(r);return;}
   if("Убрать из медиатеки".equals(selected)){remove(r);return;}
   if("Скачать повторно".equals(selected)){retryMissing(r);return;}
   switch(w){case 0:checkAction(r,0);break;case 1:checkAction(r,1);break;case 2:details(r);break;case 3:toggleFavorite(r);break;case 4:assignCategory(r);break;case 5:if(r.j.optBoolean("localConversion"))details(r);else a.showHistoryMetrics(r.j);break;}
  }).setNegativeButton("Отмена",null).show();
 }

 private void conversionOptions(Record r){
  if(closed||actionPending)return;actionPending=true;
  actions.execute(()->{
   List<ConversionPolicy.Mode> choices;String error="";
   try{choices=LocalConversion.inspect(a.getApplicationContext(),localUri(r),r.title);}
   catch(Exception e){choices=Collections.emptyList();error="Не удалось прочитать дорожки локального файла";}
   final List<ConversionPolicy.Mode> modes=choices;final String failure=error;
   main.post(()->{
    actionPending=false;if(closed||!visible||!current(r))return;
    if(!failure.isEmpty()){toast(failure);return;}
    if(modes.isEmpty()){a.dialog().setTitle("Преобразование формата").setMessage("Для дорожек этого файла нет доступного преобразования без перекодирования. Исходный файл не изменён.").setPositiveButton("Закрыть",null).show();return;}
    String[] labels=new String[modes.size()];for(int i=0;i<modes.size();i++)labels[i]=modes.get(i).label;
    a.dialog().setTitle("Преобразовать без перекодирования").setItems(labels,(d,w)->{
     ConversionPolicy.Mode mode=modes.get(w);
     String folder=QueueStore.prefs(a).getString("folder","");
     a.dialog().setTitle(mode.label).setMessage("Будет создан новый файл в "+FolderAccess.label(folder)+". Исходный файл, его субтитры и статистика останутся без изменений. В копию переходят только выбранные медиа-дорожки. Нужен свободный объём для временного и готового файла.").setNegativeButton("Отмена",null).setPositiveButton("Преобразовать",(q,x)->startConversion(r,mode,folder)).show();
    }).setNegativeButton("Отмена",null).show();
   });
  });
 }

 private void encodingOptions(Record r){
  if(closed||actionPending)return;actionPending=true;
  actions.execute(()->{
   TranscodeEngine.Source input=null;
   try{input=TranscodeEngine.inspect(a.getApplicationContext(),localUri(r));}
   catch(Exception|LinkageError e){QueueDiagnostics.log(a,"encoding inspection failed "+e.getClass().getSimpleName());}
   final TranscodeEngine.Source source=input;
   main.post(()->{
    actionPending=false;if(closed||!visible||!current(r))return;
    if(source==null){toast("Не удалось прочитать параметры исходного файла");return;}
    List<TranscodePolicy.Mode> modes=source.modes();
    if(modes.isEmpty()){a.dialog().setTitle("Перекодирование").setMessage("Для этого файла нет доступных системных кодеков или неизвестна длительность. Исходный файл не изменён.").setPositiveButton("Закрыть",null).show();return;}
    String[] labels=new String[modes.size()];for(int i=0;i<labels.length;i++)labels[i]=modes.get(i).label;
    a.dialog().setTitle("Выберите формат перекодирования").setItems(labels,(d,w)->encodingSettings(r,source,modes.get(w))).setNegativeButton("Отмена",null).show();
   });
  });
 }
 private Spinner encodingSpinner(LinearLayout panel,String label,List<String> items,int initial){
  TextView title=a.text(label,14);title.setPadding(0,a.dp(8),0,a.dp(4));panel.addView(title);
  Spinner spinner=new Spinner(a,Spinner.MODE_DIALOG);spinner.setPrompt(label);
  spinner.setAdapter(new FormatRowAdapter(a,items));spinner.setSelection(Math.max(0,Math.min(initial,items.size()-1)));panel.addView(spinner,new LinearLayout.LayoutParams(-1,-2));return spinner;
 }
 private void encodingSettings(Record record,TranscodeEngine.Source input,TranscodePolicy.Mode mode){
  if(closed||actionPending||!current(record))return;
  LinearLayout panel=new LinearLayout(a);panel.setOrientation(1);panel.setPadding(a.dp(20),a.dp(8),a.dp(20),a.dp(12));
  ArrayList<TranscodePolicy.Dimensions> dimensions=new ArrayList<>();ArrayList<String> sizeLabels=new ArrayList<>();
  ArrayList<Integer> rates=new ArrayList<>();ArrayList<String> rateLabels=new ArrayList<>();
  ArrayList<Integer> frames=new ArrayList<>();ArrayList<String> frameLabels=new ArrayList<>();
  Spinner dimensionSpinner=null,videoSpinner=null,frameSpinner=null,audioSpinner=null;
  if(mode.video()){
   int suggested=0;
   for(int side:TranscodePolicy.SHORT_SIDES)try{
    TranscodePolicy.Dimensions d=TranscodePolicy.dimensions(input.width,input.height,side);
    if(!sizeLabels.contains(d.label())){if(Math.min(d.width,d.height)<=1080&&sizeLabels.size()>0&&Math.min(dimensions.get(dimensions.size()-1).width,dimensions.get(dimensions.size()-1).height)>1080)suggested=dimensions.size();dimensions.add(d);sizeLabels.add(d.label());}
   }catch(IllegalArgumentException ignored){}
   if(dimensions.isEmpty()){toast("Нет поддерживаемого размера кадра");return;}
   dimensionSpinner=encodingSpinner(panel,"Разрешение без увеличения",sizeLabels,suggested);
   for(int b:TranscodePolicy.VIDEO_KBPS){rates.add(b);rateLabels.add(b+" кбит/с");}
   videoSpinner=encodingSpinner(panel,"Целевой битрейт видео",rateLabels,rates.indexOf(4000));
   for(int f:TranscodePolicy.FPS)if(f==0||input.fps<=0||f<=input.fps+1){frames.add(f);frameLabels.add(f==0?"Исходная частота": "До "+f+" FPS");}
   frameSpinner=encodingSpinner(panel,"Частота кадров",frameLabels,0);
  }
  ArrayList<Integer> audios=new ArrayList<>();ArrayList<String> audioLabels=new ArrayList<>();
  if(mode.audio()){
   int[] values=mode==TranscodePolicy.Mode.MP3?TranscodePolicy.mp3Bitrates(input.sampleRate):TranscodePolicy.AUDIO_KBPS;
   for(int b:values){audios.add(b);audioLabels.add(b+" кбит/с");}
   audioSpinner=encodingSpinner(panel,"Целевой битрейт звука",audioLabels,audios.indexOf(128));
  }
  final Spinner ds=dimensionSpinner,vs=videoSpinner,fs=frameSpinner,as=audioSpinner;
  TextView estimate=a.text("",14);estimate.setPadding(0,a.dp(12),0,a.dp(8));panel.addView(estimate);
  java.util.function.Supplier<TranscodePolicy.Request> request=()->{
   TranscodePolicy.Dimensions d=mode.video()?dimensions.get(ds.getSelectedItemPosition()):null;
   return new TranscodePolicy.Request(mode,d==null?0:d.width,d==null?0:d.height,mode.video()?rates.get(vs.getSelectedItemPosition()):0,
    mode.audio()?audios.get(as.getSelectedItemPosition()):0,mode.video()?frames.get(fs.getSelectedItemPosition()):0);
  };
  Runnable update=()->{try{
   TranscodePolicy.Request q=request.get();long n=q.estimate(input.duration(mode));
   estimate.setText("Резерв временного файла (оценка): "+ByteFormat.selectionSize(n,"estimate")+"\nФактический размер зависит от кодека. Для сохранения потребуется дополнительное место.");
  }catch(RuntimeException ignored){}};
  AdapterView.OnItemSelectedListener listen=new AdapterView.OnItemSelectedListener(){
   public void onItemSelected(AdapterView<?> parent,View view,int position,long id){update.run();}
   public void onNothingSelected(AdapterView<?> parent){}
  };
  for(Spinner s:new Spinner[]{ds,vs,fs,as})if(s!=null)s.setOnItemSelectedListener(listen);
  update.run();
  TextView note=a.text("Будет создана новая копия с потерями качества. Исходный файл, его субтитры и статистика останутся без изменений. При сильном нагреве обработка будет остановлена.",13);panel.addView(note);
  ScrollView scroll=new ScrollView(a);scroll.addView(panel);
  a.dialog().setTitle(mode.label).setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Перекодировать",(dialog,w)->{
   try{TranscodePolicy.Request q=request.get();String folder=QueueStore.prefs(a).getString("folder","");
    a.dialog().setTitle("Начать перекодирование?").setMessage(q.label()+"\n\nПапка: "+FolderAccess.label(folder)).setNegativeButton("Отмена",null).setPositiveButton("Начать",(qd,x)->startConversion(record,null,q,folder)).show();
   }catch(RuntimeException e){toast("Некорректные параметры перекодирования");}
  }).show();
 }
 private void startConversion(Record r,ConversionPolicy.Mode mode,String folder){
  startConversion(r,mode,null,folder);
 }
 private void startConversion(Record r,ConversionPolicy.Mode mode,TranscodePolicy.Request request,String folder){
  if(closed||actionPending||!current(r))return;
  actionPending=true;
  final ConversionPolicy.Control control=new ConversionPolicy.Control();conversionControl=control;
  final AlertDialog dialog=a.dialog().setTitle(request==null?"Преобразование":"Перекодирование").setMessage("Подготовка…").setNegativeButton("Отменить",null).setCancelable(false).create();
  conversionDialog=dialog;dialog.show();
  dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->{
   boolean cancelled=control.cancel();dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
   dialog.setMessage(cancelled?"Отмена запрошена…":"Завершается сохранение…");
  });
  actions.execute(()->{
   String result;boolean ok=false;
   try{
    LocalConversion.Progress progress=message->main.post(()->{if(!closed&&conversionDialog==dialog&&!control.cancelled())dialog.setMessage(message);});
    result="Сохранено: "+(request==null?LocalConversion.run(a.getApplicationContext(),r.j,mode,folder,control,progress):LocalConversion.runEncoded(a.getApplicationContext(),r.j,request,folder,control,progress));ok=true;
   }
   catch(Exception|LinkageError e){
    QueueDiagnostics.log(a,"local conversion "+(control.cancelled()?"cancelled":"failed")+" mode="+(request==null?mode.name():"encode_"+request.mode.name())+" error="+e.getClass().getSimpleName());
    result=control.cancelled()?"Преобразование отменено. Исходный файл сохранён.":"Не удалось преобразовать файл. Исходный файл сохранён. "+(e instanceof java.io.IOException&&e.getMessage()!=null?e.getMessage():"Формат или хранилище не поддерживается");
   }
   final String message=result;final boolean saved=ok;
   main.post(()->{
    actionPending=false;conversionControl=null;conversionDialog=null;if(closed)return;
    dialog.dismiss();refreshFromStore();scan(true);
    a.dialog().setTitle(saved?"Преобразование завершено":"Преобразование").setMessage(message).setPositiveButton("Закрыть",null).show();
   });
  });
 }
 private void retryMissing(Record r){
  if(closed||actionPending)return;actionPending=true;
  actions.execute(()->{Probe p=probe(r);a.runOnUiThread(()->{
   actionPending=false;if(closed||!visible||!current(r))return;applyProbe(r,p);render(true);
   if(p.state==LibraryPolicy.AVAILABLE){toast("Файл уже доступен");return;}
   a.retryHistory(r.j);
  });});
 }
 private void remove(Record r){
  if(actionPending)return;
  a.dialog().setTitle("Убрать из медиатеки?").setMessage("Запись будет удалена. Сам файл останется в папке сохранения.").setNegativeButton("Отмена",null).setPositiveButton("Убрать",(d,w)->{
   if(!current(r)){toast("Запись изменилась");return;}
   try{HistoryStore.remove(a,r.id);refreshFromStore();}catch(RuntimeException e){toast("Не удалось удалить запись");}
  }).show();
 }
 private void deleteBundle(Record r){
  if(closed||actionPending||!BundleStorage.canDelete(r.j))return;
  a.dialog().setTitle("Удалить видео и субтитры?").setMessage("Будут удалены оба файла этого комплекта и запись медиатеки. Другие файлы в папке останутся.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(dialog,which)->{
   if(closed||actionPending||!current(r)){toast("Запись изменилась");return;}
   actionPending=true;
   actions.execute(()->{
    String message;
    try{
     if(!HistoryStore.bundleCurrent(a,r.j))throw new IllegalStateException("Запись изменилась");
     boolean folderRemoved=BundleStorage.deletePair(a,r.j);
     if(!HistoryStore.removeBundleIfCurrent(a,r.j))message="Файлы удалены; запись изменилась";
     else message=folderRemoved?"Видео, субтитры и пустая папка удалены":"Видео и субтитры удалены; папка оставлена без изменений";
    }catch(Exception e){message="Не удалось удалить весь комплект. Проверьте файлы и разрешения; запись сохранена.";}
    final String result=message;
    a.runOnUiThread(()->{
     actionPending=false;if(closed)return;
     probes.remove(r.key);covers.remove(r.key);failed.remove(r.key);
     refreshFromStore();scan(true);toast(result);
    });
   });
  }).show();
 }
 private void missing(Record r){
  a.menu("Файл недоступен",r.title,new String[]{"Скачать повторно","Повторить проверку","Информация","Убрать из медиатеки"},new int[]{R.drawable.ic_download,R.drawable.ui_search,R.drawable.ui_document,R.drawable.ui_trash},new boolean[]{!r.j.optString("url").isEmpty(),true,true,true},w->{
   if(w==0)retryMissing(r);else if(w==1)scan(true);else if(w==2)details(r);else remove(r);
  });
 }
 private void checkAction(Record r,int action){
  if(closed||actionPending)return;actionPending=true;actions.execute(()->{Probe p=probe(r);a.runOnUiThread(()->{
   actionPending=false;if(closed||!visible||!current(r))return;applyProbe(r,p);render(true);
   if(p.state!=LibraryPolicy.AVAILABLE){missing(r);return;}
   if(action==0)a.openAvailable(r.j);else a.shareAvailable(r.j);
  });});
 }
 private void details(Record r){
  if(closed||actionPending)return;actionPending=true;actions.execute(()->{
   Probe p=probe(r);String[] meta=new String[5];
   if(p.state==LibraryPolicy.AVAILABLE){
    MediaMetadataRetriever retriever=null;
    try{
     retriever=new MediaMetadataRetriever();retriever.setDataSource(a,localUri(r));
     meta[0]=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
     meta[1]=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
     meta[2]=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
     meta[3]=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE);
     meta[4]=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
    }catch(Exception ignored){}finally{try{if(retriever!=null)retriever.release();}catch(Exception ignored){}}
   }
   a.runOnUiThread(()->{
    actionPending=false;if(closed||!visible||!current(r))return;applyProbe(r,p);render(true);
    LinearLayout panel=new LinearLayout(a);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(a.dp(20),a.dp(8),a.dp(20),a.dp(12));
    Bitmap preview=covers.get(r.key);if(preview!=null){ImageView image=new ImageView(a);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setImageBitmap(preview);panel.addView(image,new LinearLayout.LayoutParams(-1,a.dp(150)));}
    addDetail(panel,"Название",r.title);addDetail(panel,"Состояние",state(p));addDetail(panel,"Размер",size(r,p));addDetail(panel,"Дата загрузки",date(r));
    addDetail(panel,"Источник",r.source.isEmpty()?"—":r.source);addDetail(panel,"Категория",r.category.isEmpty()?"Без категории":r.category);addDetail(panel,"Избранное",r.favorite?"Да":"Нет");
    addDetail(panel,"Длительность медиа",duration(meta[0]));String resolution=meta[1]!=null&&meta[2]!=null?meta[1]+" × "+meta[2]+("90".equals(meta[4])||"270".equals(meta[4])?" · поворот "+meta[4]+"°":""):"—";
    addDetail(panel,"Разрешение",resolution);addDetail(panel,"Битрейт",bitrate(meta[3]));if(r.j.optBoolean("localConversion")){addDetail(panel,"Исходный файл",r.j.optString("convertedFrom","—"));addDetail(panel,"Время преобразования",MainActivity.elapsed(r.j.optLong("conversionDurationMs")));addDetail(panel,"Метод",r.j.optString("conversionMethod","Без перекодирования"));if(!r.j.optString("conversionSettings").isEmpty())addDetail(panel,"Запрошенные параметры",r.j.optString("conversionSettings"));}else addDetail(panel,"Время загрузки",r.j.optString("duration","—"));addDetail(panel,"Субтитры",SubtitleSpec.label(r.j.optString("subtitle")));if(!r.j.optString("subtitleName").isEmpty())addDetail(panel,"Файл субтитров",r.j.optString("subtitleName"));if(!r.j.optString("bundleFolder").isEmpty())addDetail(panel,"Папка комплекта",r.j.optString("bundleFolder"));
    ScrollView scroll=new ScrollView(a);scroll.addView(panel);a.dialog().setTitle("Информация о файле").setView(scroll).setPositiveButton("Закрыть",null).show();
   });
  });
 }
 private void addDetail(LinearLayout panel,String label,String value){
  TextView key=a.text(label,12);key.setTextColor(0xffaaaaaa);key.setPadding(0,a.dp(8),0,0);panel.addView(key);
  TextView text=a.text(value,15);text.setTextIsSelectable(true);panel.addView(text);
 }
 private static String duration(String value){try{return MainActivity.elapsed(Long.parseLong(value));}catch(Exception e){return "—";}}
 private static String bitrate(String value){try{return String.format(Locale.US,"%.2f Мбит/с",Long.parseLong(value)/1_000_000.0);}catch(Exception e){return "—";}}
 private void toast(String message){Toast.makeText(a,message,Toast.LENGTH_SHORT).show();}
}
