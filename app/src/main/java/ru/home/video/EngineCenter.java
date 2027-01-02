package ru.home.video;

import android.app.Dialog;
import android.content.ContentValues;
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
import java.util.Locale;

/** On-demand local inventory. No network checks, timers or arbitrary executable upgrades. */
final class EngineCenter {
 private final MainActivity a;
 private final Dialog dialog;
 private final Button refresh,export;
 private final TextView versionView;
 private boolean loading,exporting;
 private String report="";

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
  sources.addView(BrandUi.text(a,"Не проверено. Версия и загрузка модуля не гарантируют доступность конкретного сайта.",14,BrandUi.MUTED,false));
  LinearLayout update=BrandUi.card(a,body);BrandUi.heading(a,update,"Обновление движка");
  update.addView(BrandUi.text(a,"Только в составе подписанного APK VidLode. Проверка обновлений и переключение версий будут добавлены отдельно.",14,BrandUi.MUTED,false));
  dialog.setContentView(root);dialog.show();dialog.getWindow().setLayout(-1,-1);root.requestApplyInsets();
  refresh();
 }
 static void show(MainActivity activity){new EngineCenter(activity);}
 private static String version(String v){
  return v!=null&&v.matches("[A-Za-z0-9][A-Za-z0-9._+\\-]{0,79}")?v:"Нет проверенных данных";
 }
 private void refresh(){
  if(loading||!dialog.isShowing())return;
  loading=true;refresh.setEnabled(false);export.setEnabled(false);
  versionView.setText("Получение локальных сведений…");
  new Thread(()->{
   String details;
   try{
    JSONObject info=new JSONObject(Python.getInstance().getModule("engine_dispatcher").callAttr("runtime_info").toString());
    JSONArray engines=info.getJSONArray("engines");
    JSONObject engine=engines.getJSONObject(0);
    if(!"yt-dlp".equals(info.getString("selected_engine"))||!"yt-dlp".equals(engine.getString("id"))||engines.length()!=1)
     throw new IllegalStateException("unknown registry");
    String status="loaded".equals(engine.optString("status"))?"Модуль загружен":"Модуль недоступен";
    details="Выбранный движок: yt-dlp\nСостояние: "+status
      +"\nyt-dlp: "+version(engine.optString("version"))
      +"\nPython: "+version(info.optString("python_version"))
      +"\nyt-dlp-ejs: "+version(info.optString("ejs_version"))
      +"\nFFmpeg: не интегрирован в VidLode\nFFprobe: не интегрирован в VidLode";
   }catch(Exception e){
    details="Выбранный движок: yt-dlp\nСостояние: не удалось получить данные\nВерсии: нет проверенных данных";
   }
   String at=new SimpleDateFormat("dd.MM.yyyy HH:mm:ss",Locale.getDefault()).format(new Date());
   final String shown=details+"\nПроверено локально: "+at;
   final String payload="VidLode "+BuildConfig.VERSION_NAME+" — сведения о движках\n"+shown
     +"\nДоступность источников: не проверено"
     +"\nРежим обновления: подписанный APK\n";
   a.runOnUiThread(()->{
    loading=false;if(!dialog.isShowing()||a.isFinishing()||a.isDestroyed())return;
    report=payload;versionView.setText(shown);refresh.setEnabled(true);export.setEnabled(!exporting);
   });
  },"VidLode-engine-info").start();
 }
 private void saveReport(){
  if(report.isEmpty()||loading||exporting)return;
  final String payload=report;
  exporting=true;export.setEnabled(false);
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
    if(dialog.isShowing()&&!loading)export.setEnabled(true);
    Toast.makeText(a,saved?"Отчёт сохранён в Download/VidLode":"Не удалось сохранить отчёт",Toast.LENGTH_LONG).show();
   });
  },"VidLode-engine-export").start();
 }
}
