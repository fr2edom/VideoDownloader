package ru.home.video;

import android.app.AlertDialog;
import android.widget.*;
import java.util.ArrayList;

/** On-demand settings, no periodic directory scan or foreground service. */
final class CacheSettings {
 private final MainActivity a;
 private final CacheManager cache;
 private final ArrayList<Button> controls=new ArrayList<>();
 private TextView usage,limitLabel,feedback;
 private AlertDialog dialog;
 private boolean busy;
 CacheSettings(MainActivity a){this.a=a;cache=CacheManager.get(a);}
 void show(){
  LinearLayout body=new LinearLayout(a);body.setOrientation(1);body.setPadding(a.dp(18),a.dp(8),a.dp(18),a.dp(12));
  usage=a.text("Подсчёт кеша…",16);body.addView(usage);
  limitLabel=a.text("",15);limitLabel.setPadding(0,a.dp(12),0,a.dp(4));body.addView(limitLabel);
  add(body,"Изменить лимит",this::chooseLimit);
  add(body,"Обновить размер",()->run(0,0));
  add(body,"Очистить выбранное",this::chooseClear);
  add(body,"Очистить весь кеш",()->confirm(ManagedCache.ALL));
  feedback=a.text("",14);feedback.setTextColor(0xff80b82d);body.addView(feedback);
  TextView info=a.text("Дисковый кеш содержит миниатюры медиатеки и картинки предпросмотра поиска. Старые изображения удаляются автоматически при достижении лимита. Очередь, частичные и готовые загрузки, история, статистика, категории и настройки не очищаются. Системные и служебные файлы среды Python не входят в этот кеш.",13);
  info.setPadding(0,a.dp(12),0,0);body.addView(info);
  ScrollView scroll=new ScrollView(a);scroll.setVerticalScrollBarEnabled(false);scroll.addView(body);
  dialog=a.dialog().setTitle("Управление кешем").setView(scroll).setPositiveButton("Закрыть",null).create();
  dialog.show();run(0,0);
 }
 private Button add(LinearLayout panel,String label,Runnable click){
  Button b=new Button(a);b.setText(label);b.setAllCaps(false);b.setOnClickListener(v->{if(!busy)click.run();});controls.add(b);panel.addView(b);return b;
 }
 private String formattedLimit(int n){return n==0?"Без ограничений":ByteFormat.size(n*1024L*1024);}
 private void chooseLimit(){
  int current=cache.limit(),checked=0;String[] labels=new String[ManagedCache.LIMITS.length];
  for(int i=0;i<labels.length;i++){int n=ManagedCache.LIMITS[i];labels[i]=formattedLimit(n);if(n==current)checked=i;}
  a.dialog().setTitle("Лимит дискового кеша").setSingleChoiceItems(labels,checked,(d,w)->{
   d.dismiss();run(2,ManagedCache.LIMITS[w]);
  }).setNegativeButton("Отмена",null).show();
 }
 private void chooseClear(){
  String[] items={"Миниатюры медиатеки (диск и ОЗУ)","Картинки предпросмотра поиска","Временные файлы кеша"};
  boolean[] selected={false,false,false};
  a.dialog().setTitle("Выберите, что очистить").setMultiChoiceItems(items,selected,(d,w,b)->selected[w]=b)
   .setNegativeButton("Отмена",null).setPositiveButton("Продолжить",(d,w)->{
    int mask=0;for(int i=0;i<selected.length;i++)if(selected[i])mask|=1<<i;
    if(mask==0)Toast.makeText(a,"Ничего не выбрано",Toast.LENGTH_SHORT).show();else confirm(mask);
   }).show();
 }
 private void confirm(int mask){
  a.dialog().setTitle(mask==ManagedCache.ALL?"Очистить весь кеш?":"Очистить выбранный кеш?")
   .setMessage("Будут удалены только выбранные временные изображения и файлы кеша. Скачанные и незавершённые видео, очередь, медиатека и настройки сохранятся. Миниатюры при необходимости создадутся повторно.")
   .setNegativeButton("Отмена",null).setPositiveButton("Очистить",(d,w)->run(1,mask)).show();
 }
 private void run(int action,int value){
  if(busy)return;busy=true;for(Button b:controls)b.setEnabled(false);
  feedback.setText(action==0?"Подсчёт…":action==1?"Очистка…":"Применение лимита…");
  cache.settingsWorker.execute(()->{
   ManagedCache.Snapshot s=null;ManagedCache.Result result=null;String error=null;
   try{
    if(action==1)result=cache.disk.clear(value);
    else if(action==2)result=cache.setLimit(value);
    s=result==null?cache.disk.snapshot():result.remaining;
    if(action!=0)QueueDiagnostics.log(a.getApplicationContext(),"cache action="+(action==1?"clear":"limit")+" limitMiB="+cache.limit()+" freed="+result.freed+" failed="+result.failed+" remaining="+s.total());
   }catch(Exception e){error="Не удалось полностью выполнить операцию. Обновите размер и повторите.";}
   final ManagedCache.Snapshot data=s;final ManagedCache.Result done=result;final String fail=error;
   a.runOnUiThread(()->{
    if(a.isDestroyed()||a.isFinishing())return;
    if(action==1&&(value&ManagedCache.MEDIA)!=0&&a.library!=null)a.library.clearCachedCovers();
    if(!dialog.isShowing())return;
    busy=false;for(Button b:controls)b.setEnabled(true);
    limitLabel.setText("Лимит дискового кеша: "+formattedLimit(cache.limit()));
    if(data!=null)usage.setText("Всего на диске: "+ByteFormat.size(data.total())+
     "\nМиниатюры медиатеки: "+ByteFormat.size(data.media)+"\nПредпросмотр поиска: "+ByteFormat.size(data.search)+
     "\nВременные файлы кеша: "+ByteFormat.size(data.temp)+"\nФайлов: "+data.entries+
     "\nКеш миниатюр в ОЗУ: "+ByteFormat.size(a.library==null?0:a.library.cachedMemoryBytes()));
    else usage.setText("Размер кеша недоступен");
    String message=fail!=null?fail:done==null?"":"Освобождено на диске: "+ByteFormat.size(done.freed)+(done.failed>0?"\nНе удалось удалить файлов: "+done.failed:"");
    if(data!=null&&data.total()>ManagedCache.limitBytes(cache.limit()))message+="\nЛимит пока превышен: часть файлов не удалось очистить.";
    feedback.setText(message);
   });
  });
 }
}
