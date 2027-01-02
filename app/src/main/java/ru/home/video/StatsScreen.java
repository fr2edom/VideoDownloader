package ru.home.video;

import android.app.Dialog;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Supplier;

/** Full-window, on-demand report; no permanent observer or sampling timer. */
final class StatsScreen {
 private final MainActivity a;
 private final Dialog dialog;
 private final LinearLayout body;
 private LinearLayout panel;
 private final Supplier<DownloadMetrics> source;
 private JSONObject record;
 private final QueueStore.Job job;
 private JSONObject metadata=new JSONObject();
 private String report="";
 private boolean metadataLoading;
 private StatsScreen(MainActivity a,JSONObject record,QueueStore.Job job,Supplier<DownloadMetrics> source){
  this.a=a;this.record=record;this.job=job;this.source=source;
  dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
  LinearLayout root=BrandUi.column(a);root.setBackgroundColor(BrandUi.BACKGROUND);BrandUi.insets(root);
  root.addView(BrandUi.header(a,"Расширенная статистика"));
  Button back=BrandUi.button(a,"Назад",R.drawable.ui_back,false);
  Button refresh=BrandUi.button(a,"Обновить",R.drawable.ui_refresh,false);
  Button export=BrandUi.button(a,"Экспорт TXT",R.drawable.ui_document,true);
  back.setOnClickListener(v->dialog.dismiss());refresh.setOnClickListener(v->refresh());export.setOnClickListener(v->export());
  LinearLayout toolbar=BrandUi.actions(a,back,refresh,export);toolbar.setPadding(a.dp(12),a.dp(8),a.dp(12),a.dp(8));root.addView(toolbar,new LinearLayout.LayoutParams(-1,-2));
  BrandUi.divider(a,root);
  ScrollView scroll=new ScrollView(a);body=BrandUi.column(a);body.setPadding(a.dp(12),a.dp(12),a.dp(12),a.dp(12));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  dialog.setContentView(root);dialog.show();dialog.getWindow().setLayout(-1,-1);root.requestApplyInsets();
  if(record!=null){
   JSONObject saved=record.optJSONObject("fileMetadata");if(saved!=null&&saved.length()>0)metadata=saved;
   else if(!record.optString("uri").isEmpty()){
    metadataLoading=true;new Thread(()->{
     JSONObject m=FileMetadata.read(a,Uri.parse(record.optString("uri")));a.runOnUiThread(()->{metadata=m;metadataLoading=false;if(dialog.isShowing())refresh();});
    },"VidLode-stats-metadata").start();
   }
  }
  refresh();
 }
 static void history(MainActivity a,JSONObject record){new StatsScreen(a,record,null,()->DownloadMetrics.decode(record.optString("metrics")));}
 static void queue(MainActivity a,QueueStore.Job job){new StatsScreen(a,null,job,()->DownloadService.metricsFor(a,job));}
 private void title(String s,StringBuilder b){
  panel=BrandUi.card(a,body);
  BrandUi.heading(a,panel,s);
  b.append('\n').append(s).append('\n');
 }
 private void line(String label,String value,StringBuilder b){
  LinearLayout row=new LinearLayout(a);row.setPadding(0,a.dp(7),0,a.dp(7));
  android.content.res.Configuration config=a.getResources().getConfiguration();
  boolean stacked=config.screenWidthDp<350||config.fontScale>=1.35f;
  TextView l=BrandUi.text(a,label,13,BrandUi.MUTED,false),r=BrandUi.text(a,value,14,BrandUi.TEXT,false);
  r.setTextIsSelectable(true);
  if(stacked){
   row.setOrientation(LinearLayout.VERTICAL);row.addView(l,new LinearLayout.LayoutParams(-1,-2));
   r.setPadding(0,a.dp(3),0,0);row.addView(r,new LinearLayout.LayoutParams(-1,-2));
  }else{
   row.setGravity(Gravity.TOP);r.setGravity(Gravity.END);
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1.15f);lp.rightMargin=a.dp(10);
   row.addView(l,lp);row.addView(r,new LinearLayout.LayoutParams(0,-2,1));
  }
  if(panel.getChildCount()>1)BrandUi.divider(a,panel);
  panel.addView(row);b.append(label).append(": ").append(value).append('\n');
 }
 private static String date(long t){return t>0?new SimpleDateFormat("dd.MM.yyyy HH:mm:ss",Locale.getDefault()).format(new Date(t)):"Нет данных";}
 private static String known(String s){return s==null||s.isEmpty()?"Нет данных":s;}
 private static String duration(long n){return MainActivity.elapsed(n);}
 private static String fmtDuration(String n){try{return duration(Long.parseLong(n));}catch(Exception e){return "Нет данных";}}
 private static String sourceName(String u){try{return known(Uri.parse(u).getHost());}catch(Exception e){return "Нет данных";}}
 private void refresh(){
  if(!dialog.isShowing())return;body.removeAllViews();panel=null;StringBuilder b=new StringBuilder("VidLode — расширенная статистика\n");
  if(record==null&&job!=null&&!DownloadService.isRunning(job.taskId)){
   try{org.json.JSONArray all=new org.json.JSONArray(HistoryStore.raw(a));for(int i=0;i<all.length();i++){JSONObject item=all.getJSONObject(i);if(job.taskId.equals(item.optString("taskId"))){record=item;JSONObject saved=record.optJSONObject("fileMetadata");if(saved!=null)metadata=saved;break;}}}catch(Exception ignored){}
  }
  DownloadMetrics metrics=record!=null?DownloadMetrics.decode(record.optString("metrics")):source.get();DownloadMetrics.Snapshot m=metrics.snapshot(SystemClock.elapsedRealtime());long now=System.currentTimeMillis();if(record==null&&!DownloadService.isRunning(job.taskId))metrics.recoverTimeline(now);DownloadTimeline t=metrics.timeline(now);boolean tracked=t.present();
  // The graph and report are a consistent on-demand snapshot. Never infer historic values from current settings.
  String name=record!=null?record.optString("name"):job.title;title(name,b);
  boolean basic=record==null||!record.optString("metrics").isEmpty();
  line("Состояние",record!=null?"Завершено":DownloadService.isRunning(job.taskId)?"Активно":DownloadService.queuedState(a,job,QueueStore.paused(a)),b);
  line("Источник",sourceName(record!=null?record.optString("url"):job.url),b);String category;try{category=record!=null?record.optString("category"):HistoryStore.categoryName(a,job.categoryId);}catch(RuntimeException e){category="Нет данных";}line("Категория",category.isEmpty()?"Без категории":category,b);
  line(record!=null?"Размер готового файла":"Оценочный размер",record!=null?ByteFormat.size(record.optLong("bytes",-1)):ByteFormat.selectionSize(m.total>0?m.total:job.estimatedBytes,m.total<=0||m.total==job.estimatedBytes?job.sizeKind:"estimate"),b);
  line("Получено",basic?ByteFormat.size(m.loaded):"Нет данных",b);
  line("Получено за все попытки (оценка)",basic?ByteFormat.size(m.observed):"Нет данных",b);
  line("Суммарное время рабочих сессий",basic?duration(m.elapsed):known(record.optString("duration")),b);
  line("Средняя скорость (оценка)",basic&&m.elapsed>0?ByteFormat.rate(m.average()):"Нет данных",b);
  line("Пиковая скорость",basic&&m.peak>0?ByteFormat.rate(m.peak):"Нет данных",b);
  if(record==null){line("Текущая скорость",ByteFormat.rate(m.speed),b);line("Осталось",m.remaining()>=0?ByteFormat.size(m.remaining()):"Нет данных",b);}
  line("Повторные попытки",basic?Long.toString(m.retries):"Нет данных",b);
  title("График скорости",b);
  if(!t.points.isEmpty()){
   TimelineGraph graph=new TimelineGraph(a,t.points);panel.addView(graph,new LinearLayout.LayoutParams(-1,a.dp(230)));
   Button minus=BrandUi.button(a,"−",0,false),plus=BrandUi.button(a,"+",0,false),whole=BrandUi.button(a,"Весь период",0,false);
   minus.setOnClickListener(v->graph.zoom(false));plus.setOnClickListener(v->graph.zoom(true));
   panel.addView(BrandUi.actions(a,minus,plus,whole),new LinearLayout.LayoutParams(-1,-2));
   SeekBar position=new SeekBar(a);position.setMax(1000);position.setProgress(1000);
   position.setProgressTintList(android.content.res.ColorStateList.valueOf(BrandUi.ACCENT));
   position.setThumbTintList(android.content.res.ColorStateList.valueOf(BrandUi.PRIMARY));
   panel.addView(position);whole.setOnClickListener(v->{graph.reset();position.setProgress(1000);});position.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean user){graph.position(p/1000f);}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
   panel.addView(BrandUi.text(a,"Измерения по времени; при длительной загрузке точки прореживаются. Для масштаба используйте +/− и ползунок.",12,BrandUi.MUTED,false));
   b.append("Дата и время; байт/с\n");for(DownloadTimeline.Point p:t.points)b.append(date(p.time)).append("; ").append(p.rate).append('\n');
  }else if(m.samples.length>0){
   SpeedGraph graph=new SpeedGraph(a);graph.setPoints(m.samples);panel.addView(graph,new LinearLayout.LayoutParams(-1,a.dp(100)));
   line("Исторический график","Последние "+m.samples.length+" измерений, время точек не сохранено",b);
   for(long n:m.samples)b.append(n).append(" Б/с\n");
  }else line("Измерения","Нет данных",b);
  title("Время и события",b);
  line("Полнота истории",!tracked?"Нет данных":t.partial?"Неполная — учёт начат позднее или сессия прервана":"Записана с добавления задания",b);
  line("Добавлено в очередь",date(t.added),b);line("Начало загрузки",date(t.firstStart),b);
  line("Окончание загрузки",date(t.finished>0?t.finished:record!=null?record.optLong("date"):0),b);
  String[] keys={"queued","formats","transfer","paused","merge","processing","publish","network","retry","error"};
  for(String key:keys)line(DownloadTimeline.label(key),tracked?duration(t.duration(key,now)):"Нет данных",b);
  line("Количество пауз",tracked?Long.toString(t.pauses):"Нет данных",b);line("Возобновления",tracked?Long.toString(t.resumes):"Нет данных",b);line("Переходы в ожидание сети",tracked?Long.toString(t.disconnects):"Нет данных",b);
  title("Характеристики файла",b);
  if(metadataLoading)line("Метаданные","Чтение локального файла…",b);
  line("Контейнер",known(metadata.optString("container")),b);String w=metadata.optString("width"),h=metadata.optString("height");line("Разрешение",!w.isEmpty()&&!h.isEmpty()?w+" × "+h:"Нет данных",b);
  line("Частота кадров",metadata.optString("fps").isEmpty()?"Нет данных":metadata.optString("fps")+" FPS",b);line("Продолжительность",fmtDuration(metadata.optString("duration")),b);line("Видеокодек",known(metadata.optString("video")),b);line("Аудиокодек",known(metadata.optString("audio")),b);
  long bitrate=metadata.optLong("bitrate",0);line("Средний битрейт",bitrate>0?String.format(Locale.US,"%.2f Мбит/с",bitrate/1_000_000.0):"Нет данных",b);
  title("Параметры загрузки",b);
  EngineTrace engine=record!=null?EngineTrace.decode(record.optString("engineTrace")):metrics.engineTrace();
  if(record!=null&&record.optBoolean("localConversion"))line("Движок загрузки","Не применимо — локальная конвертация",b);
  else{
   line("Движок загрузки",engine.selected?engine.lastId:"Нет данных",b);
   line("Последняя зафиксированная версия",known(engine.last),b);
   if(engine.selected&&engine.changed){
    line("Первый зафиксированный движок",known(engine.firstId),b);
    line("Первая зафиксированная версия",known(engine.first),b);
    line("Смена версий","Зафиксированы разные движки или версии в рабочих сессиях",b);
   }
   if(engine.partial&&engine.selected)line("Учёт движка","Неполный — часть сессий или версий не зафиксирована",b);
  }
  line("Последний тип соединения",known(t.transport),b);line("Последний приоритет",known(t.priority),b);
  line("Последний общий лимит",t.global>=0?ByteFormat.limit(t.global):"Нет данных",b);line("Последний индивидуальный лимит",t.individual>=0?ByteFormat.limit(t.individual):"Нет данных",b);
  title("Хронология и изменения лимитов",b);
  if(t.eventCount>t.events.size())line("Показано","Последние "+t.events.size()+" из "+t.eventCount+" событий",b);
  if(t.events.isEmpty())line("События","Нет данных",b);
  for(DownloadTimeline.Event e:t.events)line(date(e.time),e.text,b);
  report=b.toString();
 }
 private void export(){
  String payload=report;
  new Thread(()->{
   Uri uri=null;try{
    ContentValues values=new ContentValues();values.put(MediaStore.Downloads.DISPLAY_NAME,"vidlode_statistics_"+System.currentTimeMillis()+".txt");values.put(MediaStore.Downloads.MIME_TYPE,"text/plain");values.put(MediaStore.Downloads.RELATIVE_PATH,"Download/VidLode");values.put(MediaStore.Downloads.IS_PENDING,1);
    uri=a.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);if(uri==null)throw new IOException("Нет файла");
    try(OutputStream out=a.getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("Нет доступа");out.write(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    values.clear();values.put(MediaStore.Downloads.IS_PENDING,0);a.getContentResolver().update(uri,values,null,null);a.runOnUiThread(()->Toast.makeText(a,"Статистика сохранена в Download/VidLode",Toast.LENGTH_LONG).show());
   }catch(Exception e){if(uri!=null)try{a.getContentResolver().delete(uri,null,null);}catch(Exception ignored){}a.runOnUiThread(()->Toast.makeText(a,"Не удалось экспортировать статистику",Toast.LENGTH_LONG).show());}
  },"VidLode-stats-export").start();
 }
 private static final class TimelineGraph extends View{
  final ArrayList<DownloadTimeline.Point> points;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);float scale=1,position=1;
  TimelineGraph(Context c,List<DownloadTimeline.Point> points){super(c);this.points=new ArrayList<>(points);setContentDescription("График скорости загрузки по времени");}
  void zoom(boolean in){scale=Math.max(1,Math.min(16,in?scale*2:scale/2));invalidate();}
  void position(float x){position=x;invalidate();}
  void reset(){scale=1;position=1;invalidate();}
  protected void onDraw(Canvas c){
   super.onDraw(c);if(points.isEmpty())return;float density=getResources().getDisplayMetrics().density,top=14*density,right=getWidth()-12*density,bottom=getHeight()-28*density;
   long start=points.get(0).time,span=Math.max(1,points.get(points.size()-1).time-start),window=Math.max(1,(long)(span/scale)),from=start+(long)((span-window)*position),to=from+window;
   long max=1;for(DownloadTimeline.Point p:points)max=Math.max(max,p.rate);
   paint.setTextSize(10*density);paint.setStrokeWidth(density);paint.setStyle(Paint.Style.FILL);
   float left=0;for(int i=0;i<=4;i++)left=Math.max(left,paint.measureText(ByteFormat.rate(max*i/4.0)));
   left+=12*density;if(right<=left+8*density||bottom<=top)return;
   for(int i=0;i<=4;i++){float y=bottom-(bottom-top)*i/4;paint.setColor(BrandUi.DIVIDER);c.drawLine(left,y,right,y,paint);paint.setColor(BrandUi.MUTED);c.drawText(ByteFormat.rate(max*i/4.0),2*density,y+4*density,paint);}
   paint.setColor(BrandUi.MUTED);c.drawText(MainActivity.elapsed(from-start),left,bottom+17*density,paint);String end=MainActivity.elapsed(to-start);c.drawText(end,right-paint.measureText(end),bottom+17*density,paint);
   c.save();c.clipRect(left,top,right,bottom);paint.setColor(BrandUi.ACCENT);paint.setStrokeWidth(1.7f*density);
   DownloadTimeline.Point prev=null;for(DownloadTimeline.Point p:points){float x=left+(right-left)*(p.time-from)/(float)window,y=bottom-(bottom-top)*p.rate/(float)max;if(prev!=null){float px=left+(right-left)*(prev.time-from)/(float)window,py=bottom-(bottom-top)*prev.rate/(float)max;c.drawLine(px,py,x,y,paint);}else c.drawCircle(x,y,2*density,paint);prev=p;}c.restore();
  }
 }
}

