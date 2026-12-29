package ru.home.video;

import android.app.AlertDialog;
import android.widget.*;
import java.util.ArrayList;

/** On-demand settings, no periodic directory scan or foreground service. */
final class CacheSettings {
 private final MainActivity a;
 private final CacheManager cache;
 private final ArrayList<Button> controls=new ArrayList<>();
 private TextView usage,limitLabel,feedback,partialUsage;
 private CheckBox autoCleanup;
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
  partialUsage=a.text("Подсчёт временных файлов загрузок…",15);partialUsage.setPadding(0,a.dp(12),0,a.dp(4));body.addView(partialUsage);
  autoCleanup=new CheckBox(a);autoCleanup.setText("Автоматическая очистка при пустой очереди");
  autoCleanup.setChecked(PartialCleanup.enabled(a));body.addView(autoCleanup);
  autoCleanup.setOnCheckedChangeListener((v,checked)->{if(!busy)run(4,checked?1:0);});
  add(body,"Очистить остаточные файлы",this::confirmPartial);
  feedback=a.text("",14);feedback.setTextColor(0xff80b82d);body.addView(feedback);
  TextView info=a.text("Дисковый кеш содержит миниатюры медиатеки и картинки предпросмотра поиска. Старые изображения удаляются автоматически при достижении лимита. Временные файлы загрузок не входят в лимит кеша. Остатки удаляются только при пустой очереди и отсутствии активных загрузок и поиска. Очередь, данные возобновления её заданий, готовые загрузки, история, статистика, категории и настройки не очищаются. Системные и служебные файлы среды Python не входят в этот кеш.",13);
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
 private void confirmPartial(){
  a.dialog().setTitle("Очистить остаточные файлы загрузок?")
   .setMessage("Очистка возможна только при пустой очереди, после завершения всех рабочих потоков и поиска. Готовые видео и записи медиатеки сохранятся.")
   .setNegativeButton("Отмена",null).setPositiveButton("Очистить",(d,w)->run(3,0)).show();
 }
 private void run(int action,int value){
  if(busy)return;busy=true;for(Button b:controls)b.setEnabled(false);autoCleanup.setEnabled(false);
  feedback.setText(action==0?"Подсчёт…":action==1||action==3?"Очистка…":action==4?"Сохранение настройки…":"Применение лимита…");
  cache.settingsWorker.execute(()->{
   ManagedCache.Snapshot s=null;ManagedCache.Result result=null;PartialFiles.Snapshot partial=null;PartialFiles.Result residual=null;String error=null;
   try{
    if(action==1)result=cache.disk.clear(value);
    else if(action==2)result=cache.setLimit(value);
    else if(action==3)residual=PartialCleanup.clean(a.getApplicationContext(),false);
    else if(action==4){
     if(!PartialCleanup.setEnabled(a.getApplicationContext(),value==1))throw new java.io.IOException("Настройка не сохранена");
     if(value==1)residual=PartialCleanup.clean(a.getApplicationContext(),true);
    }
    s=result==null?cache.disk.snapshot():result.remaining;
    if(action==1||action==2)QueueDiagnostics.log(a.getApplicationContext(),"cache action="+(action==1?"clear":"limit")+" limitMiB="+cache.limit()+" freed="+result.freed+" failed="+result.failed+" remaining="+s.total());
   }catch(Exception e){error="Не удалось полностью выполнить операцию. Обновите размер и повторите.";}
   try{partial=PartialCleanup.snapshot(a.getApplicationContext());}
   catch(Exception e){if(error==null)error="Не удалось полностью подсчитать временные файлы загрузок.";}
   final ManagedCache.Snapshot data=s;final ManagedCache.Result done=result;final String fail=error;
   final PartialFiles.Snapshot p=partial;final PartialFiles.Result cleared=residual;
   a.runOnUiThread(()->{
    if(a.isDestroyed()||a.isFinishing())return;
    if(action==1&&(value&ManagedCache.MEDIA)!=0&&a.library!=null)a.library.clearCachedCovers();
    if(!dialog.isShowing())return;
    for(Button b:controls)b.setEnabled(true);autoCleanup.setChecked(PartialCleanup.enabled(a));autoCleanup.setEnabled(true);busy=false;
    limitLabel.setText("Лимит дискового кеша: "+formattedLimit(cache.limit()));
    if(data!=null)usage.setText("Кеш изображений на диске: "+ByteFormat.size(data.total())+
     "\nМиниатюры медиатеки: "+ByteFormat.size(data.media)+"\nПредпросмотр поиска: "+ByteFormat.size(data.search)+
     "\nВременные файлы кеша: "+ByteFormat.size(data.temp)+"\nФайлов: "+data.entries+
     "\nКеш миниатюр в ОЗУ: "+ByteFormat.size(a.library==null?0:a.library.cachedMemoryBytes()));
    else usage.setText("Размер кеша недоступен");
    partialUsage.setText(p==null?"Размер временных файлов загрузок недоступен":
     "Временные файлы загрузок (вне лимита): "+ByteFormat.size(p.total)+
     "\nОстаточные файлы: "+(p.orphanKnown?ByteFormat.size(p.orphan):"Определяются после остановки загрузок и поиска")+
     "\nФайлов загрузок: "+p.files+(p.failed>0?"\nПодсчёт неполный: "+p.failed+" ошибок":""));
    String message=fail!=null?fail:done==null?"":"Освобождено на диске: "+ByteFormat.size(done.freed)+(done.failed>0?"\nНе удалось удалить файлов: "+done.failed:"");
    if(cleared!=null){
     if(cleared.blocked)message+=(message.isEmpty()?"":"\n")+(action==4?"Автоочистка включена. Очистка после опустошения очереди.":"Очистка не выполнена: дождитесь пустой очереди и завершения потоков и поиска, затем повторите.");
     else message+=(message.isEmpty()?"":"\n")+"Освобождено временных файлов загрузок: "+ByteFormat.size(cleared.freed)+" · файлов: "+cleared.files+
      (cleared.failed>0?"\nОшибок очистки: "+cleared.failed:"");
    }else if(action==4&&fail==null)message="Автоматическая очистка выключена";
    if(data!=null&&data.total()>ManagedCache.limitBytes(cache.limit()))message+="\nЛимит пока превышен: часть файлов не удалось очистить.";
    feedback.setText(message);
   });
  });
 }
}
