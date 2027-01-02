package ru.home.video;

import android.app.Dialog;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;
import android.widget.*;
import com.chaquo.python.Python;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;

/** Explicit checks only; metadata diagnostics share the existing private search worker. */
final class EngineCenter {
 private final MainActivity a;
 private final Dialog dialog;
 private final Button refresh,export,probe,stop,updateCheck,releaseNotes;
 private final TextView versionView,sourceView,updateView;
 private final EditText link;
 private final LinkedHashMap<String,String> results=new LinkedHashMap<>();
 private boolean loading,exporting,probing,checkingUpdate;
 private volatile boolean cancelled,closed;
 private String inventory="",installed="",updateReport="Не проверено. Канал: стабильный.";

 private EngineCenter(MainActivity activity){
  a=activity;
  dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
  LinearLayout root=BrandUi.column(a);root.setBackgroundColor(BrandUi.BACKGROUND);BrandUi.insets(root);
  root.addView(BrandUi.header(a,"Движки загрузки"));
  Button back=BrandUi.button(a,"Назад",R.drawable.ui_back,false);
  refresh=BrandUi.button(a,"Обновить",R.drawable.ui_refresh,false);
  export=BrandUi.button(a,"Экспорт TXT",R.drawable.ui_document,true);export.setEnabled(false);
  back.setOnClickListener(v->dialog.dismiss());refresh.setOnClickListener(v->refresh());export.setOnClickListener(v->saveReport());
  LinearLayout toolbar=BrandUi.actions(a,back,refresh,export);toolbar.setPadding(a.dp(12),a.dp(8),a.dp(12),a.dp(8));root.addView(toolbar,new LinearLayout.LayoutParams(-1,-2));
  BrandUi.divider(a,root);
  ScrollView scroll=new ScrollView(a);LinearLayout body=BrandUi.column(a);body.setPadding(a.dp(12),a.dp(12),a.dp(12),a.dp(12));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout versions=BrandUi.card(a,body);BrandUi.heading(a,versions,"Реестр и версии");
  versionView=BrandUi.text(a,"Получение локальных сведений…",14,BrandUi.TEXT,false);versionView.setTextIsSelectable(true);versions.addView(versionView);
  LinearLayout sources=BrandUi.card(a,body);BrandUi.heading(a,sources,"Диагностика источников");
  sources.addView(BrandUi.text(a,"Проверьте ссылку на отдельное видео, к которому у вас есть доступ. Только метаданные; файл не скачивается, текущие загрузки могут временно приостановиться.",14,BrandUi.MUTED,false));
  link=new EditText(a);link.setTextSize(15);link.setSingleLine(true);link.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  link.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
  link.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4096)});link.setSaveEnabled(false);
  link.setHint("HTTPS-ссылка на видео");sources.addView(link,new LinearLayout.LayoutParams(-1,-2));
  probe=BrandUi.button(a,"Проверить ссылку",R.drawable.ui_search,true);
  stop=BrandUi.button(a,"Отменить",R.drawable.ui_close,false);sources.addView(BrandUi.actions(a,probe,stop));
  sourceView=BrandUi.text(a,"Доступность источников: не проверено. Результаты текущего сеанса. Другие источники остаются непроверенными.",14,BrandUi.TEXT,false);
  sourceView.setPadding(0,a.dp(10),0,0);sourceView.setTextIsSelectable(true);sources.addView(sourceView);
  probe.setOnClickListener(v->probe());stop.setOnClickListener(v->{cancelled=true;stop.setEnabled(false);sourceView.setText("Отмена проверки…");});
  LinearLayout update=BrandUi.card(a,body);BrandUi.heading(a,update,"Обновление движка");
  update.addView(BrandUi.text(a,"Стабильный канал yt-dlp. Установка только в составе подписанного APK VidLode.",14,BrandUi.MUTED,false));
  updateCheck=BrandUi.button(a,"Проверить обновления",R.drawable.ui_refresh,true);
  releaseNotes=BrandUi.button(a,"Примечания к выпуску",R.drawable.ui_document,false);
  update.addView(BrandUi.actions(a,updateCheck,releaseNotes));
  updateView=BrandUi.text(a,updateReport,14,BrandUi.TEXT,false);updateView.setPadding(0,a.dp(10),0,0);updateView.setTextIsSelectable(true);update.addView(updateView);
  updateCheck.setOnClickListener(v->checkUpdate());releaseNotes.setOnClickListener(v->{
   try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(EngineUpdateCheck.RELEASE_PAGE)));}
   catch(RuntimeException e){Toast.makeText(a,"Не удалось открыть страницу релиза",Toast.LENGTH_SHORT).show();}
  });
  dialog.setOnDismissListener(d->{closed=true;cancelled=true;});
  dialog.setContentView(root);dialog.show();dialog.getWindow().setLayout(-1,-1);root.requestApplyInsets();
  refresh();
 }
 static void show(MainActivity activity){new EngineCenter(activity);}
 private static String version(String v){
  return v!=null&&v.matches("[A-Za-z0-9][A-Za-z0-9._+\\-]{0,79}")?v:"Нет проверенных данных";
 }
 private static String now(){return new SimpleDateFormat("dd.MM.yyyy HH:mm:ss",Locale.getDefault()).format(new Date());}
 private boolean visible(){return !closed&&dialog.isShowing()&&!a.isFinishing()&&!a.isDestroyed();}
 private void controls(){
  boolean ready=!loading&&!probing&&!checkingUpdate&&!exporting;
  refresh.setEnabled(ready);export.setEnabled(ready&&!inventory.isEmpty());
  probe.setEnabled(ready);link.setEnabled(!probing);stop.setEnabled(probing&&!cancelled);
  updateCheck.setEnabled(ready);
 }
 private void refresh(){
  if(loading||probing||checkingUpdate||exporting||!visible())return;
  loading=true;controls();versionView.setText("Получение локальных сведений…");
  new Thread(()->{
   String details,localVersion="";
   try{
    JSONObject info=new JSONObject(Python.getInstance().getModule("engine_dispatcher").callAttr("runtime_info").toString());
    JSONArray engines=info.getJSONArray("engines");
    JSONObject engine=engines.getJSONObject(0);
    if(!"yt-dlp".equals(info.getString("selected_engine"))||!"yt-dlp".equals(engine.getString("id"))||engines.length()!=1)
     throw new IllegalStateException("unknown registry");
    boolean loaded="loaded".equals(engine.optString("status"));
    String status=loaded?"Модуль загружен":"Модуль недоступен";
    if(loaded)localVersion=version(engine.optString("version"));
    details="Выбранный движок: yt-dlp\nСостояние: "+status
      +"\nyt-dlp: "+version(engine.optString("version"))
      +"\nPython: "+version(info.optString("python_version"))
      +"\nyt-dlp-ejs: "+version(info.optString("ejs_version"))
      +"\nFFmpeg: не интегрирован в VidLode\nFFprobe: не интегрирован в VidLode";
   }catch(Exception e){
    details="Выбранный движок: yt-dlp\nСостояние: не удалось получить данные\nВерсии: нет проверенных данных";
   }
   final String shown=details+"\nПроверено локально: "+now(),actual=localVersion;
   a.runOnUiThread(()->{
    loading=false;if(!visible())return;
    installed=actual;inventory=shown;versionView.setText(shown);controls();
   });
  },"VidLode-engine-info").start();
 }
 private String sourceReport(){
  if(results.isEmpty())return "Доступность источников: не проверено. Результаты текущего сеанса.";
  return android.text.TextUtils.join("\n\n",results.values());
 }
 private void recordProbe(String label,String reason,int count,String engineVersion){
  results.put(label,label+"\n"+EngineCheckPolicy.probeStatus(reason,count)
   +"\nДвижок: yt-dlp "+version(engineVersion)+"\nВремя результата: "+now());
  sourceView.setText(sourceReport());controls();
 }
 private void probe(){
  if(loading||probing||checkingUpdate||exporting||!visible())return;
  final String url=link.getText().toString().trim(),label=EngineCheckPolicy.sourceLabel(url),engineVersion=installed;
  String rejected=SearchDiagnostics.operationPreflight(url);
  if(!rejected.isEmpty()){recordProbe(label,rejected,0,engineVersion);return;}
  if(engineVersion.isEmpty()||"Нет проверенных данных".equals(engineVersion)){
   Toast.makeText(a,"Сначала обновите локальные сведения о движке",Toast.LENGTH_LONG).show();return;
  }
  cancelled=false;probing=true;
  boolean started=a.startEngineProbe(url,()->cancelled||closed,(reason,count)->{
   probing=false;
   if(visible())recordProbe(label,reason,count,engineVersion);
  });
  if(!started){probing=false;Toast.makeText(a,"Дождитесь завершения текущего поиска",Toast.LENGTH_SHORT).show();controls();return;}
  ((android.view.inputmethod.InputMethodManager)a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(link.getWindowToken(),0);
  link.clearFocus();sourceView.setText("Проверка "+label+"… до 60 секунд.");controls();
 }
 private void checkUpdate(){
  if(loading||probing||checkingUpdate||exporting||!visible())return;
  checkingUpdate=true;controls();updateView.setText("Запрос стабильного релиза GitHub…");
  final String engineVersion=installed;
  new Thread(()->{
   String result=EngineUpdateCheck.check(engineVersion);
   final String shown="Канал: стабильный\nУстановлено: "+version(engineVersion)+"\n"+result+"\nПопытка проверки: "+now();
   a.runOnUiThread(()->{
    checkingUpdate=false;if(!visible())return;
    updateReport=shown;updateView.setText(shown);controls();
   });
  },"VidLode-engine-update").start();
 }
 private void saveReport(){
  if(inventory.isEmpty()||loading||probing||checkingUpdate||exporting)return;
  final String payload="VidLode "+BuildConfig.VERSION_NAME+" — сведения о движках\n"+inventory
   +"\n\nДиагностика источников (текущий сеанс)\n"+sourceReport()
   +"\n\nОбновление движка\n"+updateReport+"\nРежим обновления: подписанный APK\n";
  exporting=true;controls();
  new Thread(()->{
   Uri uri=null;boolean success=false;
   try{
    ContentValues values=new ContentValues();
    values.put(MediaStore.Downloads.DISPLAY_NAME,"vidlode_engine_info_"+System.currentTimeMillis()+".txt");
    values.put(MediaStore.Downloads.MIME_TYPE,"text/plain");
    values.put(MediaStore.Downloads.RELATIVE_PATH,"Download/VidLode");
    values.put(MediaStore.Downloads.IS_PENDING,1);
    uri=a.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
    if(uri==null)throw new IOException("No file");
    try(OutputStream out=a.getContentResolver().openOutputStream(uri)){
     if(out==null)throw new IOException("No access");
     out.write(payload.getBytes(StandardCharsets.UTF_8));
    }
    values.clear();values.put(MediaStore.Downloads.IS_PENDING,0);
    if(a.getContentResolver().update(uri,values,null,null)!=1)throw new IOException("Publish failed");
    success=true;
   }catch(Exception e){
    if(uri!=null)try{a.getContentResolver().delete(uri,null,null);}catch(Exception ignored){}
   }
   final boolean saved=success;
   a.runOnUiThread(()->{
    exporting=false;
    if(a.isFinishing()||a.isDestroyed())return;
    if(visible())controls();
    Toast.makeText(a,saved?"Отчёт сохранён в Download/VidLode":"Не удалось сохранить отчёт",Toast.LENGTH_LONG).show();
   });
  },"VidLode-engine-export").start();
 }
}
