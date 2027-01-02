package ru.home.video;

import android.app.Dialog;
import android.content.ContentValues;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.Context;
import android.os.SystemClock;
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
 private final Button refresh,export,probe,stop,updateCheck,releaseNotes,paste,clear;
 private final TextView versionView,probeState,updateView;
 private final RadioButton stableChannel,nightlyChannel;
 private final LinearLayout sourceResults;
 private final EditText link;
 private final LinkedHashMap<String,EngineProbeResult> results;
 private boolean loading,exporting,probing,checkingUpdate;
 private volatile boolean cancelled,closed;
 private String inventory="",installed="",installedDirect="";
 private EngineReleaseChannel channel;

 private EngineCenter(MainActivity activity){
  a=activity;results=EngineDiagnosticsStore.load(a);channel=EngineUpdateStore.channel(a);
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
  link.setHint("HTTPS-ссылка на видео или прямой MP4");sources.addView(link,new LinearLayout.LayoutParams(-1,-2));
  probe=BrandUi.button(a,"Проверить ссылку",R.drawable.ui_search,true);
  stop=BrandUi.button(a,"Отменить",R.drawable.ui_close,false);sources.addView(BrandUi.actions(a,probe,stop));
  paste=BrandUi.button(a,"Вставить ссылку",R.drawable.ui_clipboard,false);
  clear=BrandUi.button(a,"Очистить результаты",R.drawable.ui_trash,false);
  LinearLayout extra=BrandUi.actions(a,paste,clear);extra.setPadding(0,a.dp(6),0,0);sources.addView(extra);
  probeState=BrandUi.text(a,"",14,BrandUi.MUTED,false);probeState.setPadding(0,a.dp(8),0,0);sources.addView(probeState);
  sourceResults=BrandUi.column(a);sources.addView(sourceResults);renderResults();
  paste.setOnClickListener(v->pasteLink());clear.setOnClickListener(v->clearResults());
  probe.setOnClickListener(v->probe());stop.setOnClickListener(v->{cancelled=true;stop.setEnabled(false);probeState.setText("Отмена проверки…");});
  LinearLayout update=BrandUi.card(a,body);BrandUi.heading(a,update,"Обновление движка");
  update.addView(BrandUi.text(a,"Канал проверки версий. Выбор не меняет установленный движок.",14,BrandUi.MUTED,false));
  RadioGroup channels=new RadioGroup(a);channels.setOrientation(LinearLayout.HORIZONTAL);channels.setPadding(0,a.dp(8),0,a.dp(8));
  stableChannel=BrandUi.choice(a,"Stable");
  nightlyChannel=BrandUi.choice(a,"Nightly");
  RadioGroup.LayoutParams stableParams=new RadioGroup.LayoutParams(0,-2,1);stableParams.rightMargin=a.dp(6);
  channels.addView(stableChannel,stableParams);channels.addView(nightlyChannel,new RadioGroup.LayoutParams(0,-2,1));
  channels.check(channel==EngineReleaseChannel.STABLE?stableChannel.getId():nightlyChannel.getId());update.addView(channels);
  update.addView(BrandUi.text(a,"Stable — стабильные выпуски. Nightly — экспериментальные сборки, совместимость с VidLode не подтверждена.",13,BrandUi.MUTED,false));
  updateCheck=BrandUi.button(a,"Проверить обновления",R.drawable.ui_refresh,true);
  releaseNotes=BrandUi.button(a,"Примечания к выпуску",R.drawable.ui_document,false);
  update.addView(BrandUi.actions(a,updateCheck,releaseNotes));
  updateView=BrandUi.text(a,"Не проверено",14,BrandUi.TEXT,false);updateView.setPadding(0,a.dp(10),0,0);updateView.setTextIsSelectable(true);update.addView(updateView);
  TextView safety=BrandUi.text(a,"Установка движка — только в составе подписанного APK VidLode. Для возврата к ранее проверенной версии потребуется новый подписанный APK с большим кодом версии. Перед обновлением или таким возвратом приостановите загрузки. Установка и откат из приложения недоступны.",13,BrandUi.MUTED,false);
  safety.setPadding(0,a.dp(10),0,0);update.addView(safety);
  channels.setOnCheckedChangeListener((group,id)->{
   if(checkingUpdate)return;
   channel=id==nightlyChannel.getId()?EngineReleaseChannel.NIGHTLY:EngineReleaseChannel.STABLE;
   EngineUpdateStore.select(a,channel);renderUpdate();
  });
  updateCheck.setOnClickListener(v->checkUpdate());releaseNotes.setOnClickListener(v->{
   EngineReleaseResult verified=EngineUpdateStore.success(a,channel);
   try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(channel.notesPage(verified==null?"":verified.tag))));}
   catch(RuntimeException e){Toast.makeText(a,"Не удалось открыть страницу релиза",Toast.LENGTH_SHORT).show();}
  });
  renderUpdate();
  dialog.setOnDismissListener(d->{closed=true;cancelled=true;});
  dialog.setContentView(root);dialog.show();dialog.getWindow().setLayout(-1,-1);root.requestApplyInsets();
  refresh();
 }
 static void show(MainActivity activity){new EngineCenter(activity);}
 private static String version(String v){
  String safe=EngineCheckPolicy.versionToken(v);return safe.isEmpty()?"Нет проверенных данных":safe;
 }
 private static String now(){return new SimpleDateFormat("dd.MM.yyyy HH:mm:ss",Locale.getDefault()).format(new Date());}
 private boolean visible(){return !closed&&dialog.isShowing()&&!a.isFinishing()&&!a.isDestroyed();}
 private void controls(){
  boolean ready=!loading&&!probing&&!checkingUpdate&&!exporting;
  refresh.setEnabled(ready);export.setEnabled(ready&&!inventory.isEmpty());
  probe.setEnabled(ready);link.setEnabled(!probing);stop.setEnabled(probing&&!cancelled);
  paste.setEnabled(ready);clear.setEnabled(ready&&!results.isEmpty());updateCheck.setEnabled(ready);
  stableChannel.setEnabled(ready);nightlyChannel.setEnabled(ready);releaseNotes.setEnabled(ready);
 }
 private static String bundleSummary(boolean loaded,String actualEngine,String actualEjs){
  EngineBundlePolicy.Status state=EngineBundlePolicy.compare(BuildConfig.EXPECTED_YT_DLP,BuildConfig.EXPECTED_YT_DLP_EJS,loaded,actualEngine,actualEjs);
  return "\nВерсии по конфигурации сборки: yt-dlp "+BuildConfig.EXPECTED_YT_DLP+", yt-dlp-ejs "+BuildConfig.EXPECTED_YT_DLP_EJS
   +"\nКонтроль версий: "+EngineBundlePolicy.message(state);
 }
 private void refresh(){
  if(loading||probing||checkingUpdate||exporting||!visible())return;
  loading=true;controls();versionView.setText("Получение локальных сведений…");
  new Thread(()->{
   String details,localVersion="",localDirect="";
   try{
    JSONObject info=new JSONObject(Python.getInstance().getModule("engine_dispatcher").callAttr("runtime_info").toString());
    JSONArray engines=info.getJSONArray("engines");
    JSONObject engine=engines.getJSONObject(0);
    if(!"yt-dlp".equals(info.getString("selected_engine"))||!"yt-dlp".equals(engine.getString("id"))||engines.length()!=2)
     throw new IllegalStateException("unknown registry");
    JSONObject direct=engines.getJSONObject(1);
    if(!"http-direct".equals(direct.optString("id")))throw new IllegalStateException("unknown direct registry");
    boolean directLoaded="loaded".equals(direct.optString("status"));
    if(directLoaded)localDirect=version(direct.optString("version"));
    boolean loaded="loaded".equals(engine.optString("status"));
    String status=loaded?"Модуль загружен":"Модуль недоступен";
    if(loaded)localVersion=version(engine.optString("version"));
    details="Основной движок: yt-dlp (видеоплощадки)\nСостояние: "+status
      +"\nyt-dlp: "+version(engine.optString("version"))
      +"\nPython: "+version(info.optString("python_version"))
      +"\nyt-dlp-ejs: "+version(info.optString("ejs_version"))
      +"\nFFmpeg: не интегрирован в VidLode\nFFprobe: не интегрирован в VidLode"
      +bundleSummary(loaded,engine.optString("version"),info.optString("ejs_version"))
      +"\n\nHTTP Direct: "+(directLoaded?"Модуль загружен":"Модуль недоступен")+"\nВерсия HTTP Direct: "+version(direct.optString("version"))
      +"\nАвтовыбор прямых HTTPS MP4 по ответу сервера, включая ссылки без расширения и до десяти безопасных перенаправлений. HLS/DASH — отдельные движки не интегрированы. Доступность файла проверяется отдельно.";
   }catch(Exception e){
    details="Выбранный движок: yt-dlp\nСостояние: не удалось получить данные\nВерсии: нет проверенных данных"+bundleSummary(false,"","");
   }
   final String shown=details+"\nПроверено локально: "+now(),actual=localVersion,actualDirect=localDirect;
   a.runOnUiThread(()->{
    loading=false;if(!visible())return;
    installed=actual;installedDirect=actualDirect;inventory=shown;versionView.setText(shown);renderUpdate();controls();
   });
  },"VidLode-engine-info").start();
 }
 private static String date(long at){return new SimpleDateFormat("dd.MM.yyyy HH:mm:ss",Locale.getDefault()).format(new Date(at));}
 private static String duration(long ms){return String.format(Locale.getDefault(),"%.2f с",ms/1000.0);}
 private String resultText(EngineProbeResult r){
  return EngineCheckPolicy.probeStatus(r.reason,r.formats)+"\nДвижок: "+("Прямой HTTPS (MP4)".equals(r.label)?"http-direct":"yt-dlp")+" "+version(r.version)
    +"\nВремя результата: "+date(r.time)+"\nДлительность проверки: "+duration(r.elapsed)
    +(r.direct.isEmpty()?"":"\n\nHTTP-диагностика:\n"+DirectHttpDiagnostics.describe(r.direct));
 }
 private String sourceReport(){
  if(results.isEmpty())return "Доступность источников: не проверено.";
  StringBuilder out=new StringBuilder();
  for(EngineProbeResult r:results.values()){
   if(out.length()>0)out.append("\n\n");
   out.append(r.label).append(" — ").append(r.state()).append('\n').append(resultText(r));
  }
  return out.toString();
 }
 private void renderResults(){
  sourceResults.removeAllViews();
  if(results.isEmpty()){
   sourceResults.addView(BrandUi.text(a,"Доступность источников: не проверено",14,BrandUi.MUTED,false));return;
  }
  sourceResults.addView(BrandUi.text(a,"Последние результаты по источникам (сохранены локально)",13,BrandUi.MUTED,false));
  for(EngineProbeResult r:results.values()){
   LinearLayout item=BrandUi.column(a);item.setPadding(a.dp(10),a.dp(9),a.dp(10),a.dp(9));
   item.setBackground(BrandUi.rounded(a,BrandUi.BACKGROUND,10));
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=a.dp(7);sourceResults.addView(item,lp);
   item.addView(BrandUi.text(a,r.label,14,BrandUi.TEXT,true));
   int color="success".equals(r.reason)?BrandUi.PRIMARY:"cancelled".equals(r.reason)?BrandUi.MUTED:0xffef7777;
   TextView state=BrandUi.text(a,r.state(),14,color,true);state.setPadding(0,a.dp(4),0,a.dp(4));item.addView(state);
   TextView text=BrandUi.text(a,resultText(r),13,BrandUi.TEXT,false);text.setTextIsSelectable(true);item.addView(text);
  }
 }
 private void recordProbe(String label,String reason,int count,String engineVersion,long started){
  recordProbe(label,reason,count,engineVersion,started,"");
 }
 private void recordProbe(String label,String reason,int count,String engineVersion,long started,String direct){
  EngineProbeResult item=EngineProbeResult.create(label,reason,count,engineVersion,System.currentTimeMillis(),SystemClock.elapsedRealtime()-started,direct);
  if(item!=null){results.put(label,item);EngineDiagnosticsStore.save(a,results);}
  probeState.setText("");renderResults();controls();
 }
 private void pasteLink(){
  try{
   ClipboardManager manager=(ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);
   ClipData clip=manager==null?null:manager.getPrimaryClip();
   CharSequence value=clip==null||clip.getItemCount()==0?null:clip.getItemAt(0).getText();
   if(value!=null&&value.length()>0){link.setText(value);link.setSelection(link.length());return;}
  }catch(RuntimeException ignored){}
  Toast.makeText(a,"В буфере обмена нет текста",Toast.LENGTH_SHORT).show();
 }
 private void clearResults(){
  if(results.isEmpty()||probing||loading||checkingUpdate||exporting)return;
  new android.app.AlertDialog.Builder(a).setTitle("Очистить диагностику?")
   .setMessage("Будут удалены только сохранённые результаты диагностики источников.")
   .setPositiveButton("Очистить",(d,w)->{
    if(!visible()||probing||loading||checkingUpdate||exporting)return;
    EngineDiagnosticsStore.clear(a);results.clear();probeState.setText("");renderResults();controls();
   }).setNegativeButton("Отмена",null).show();
 }
 private void probe(){
  if(loading||probing||checkingUpdate||exporting||!visible())return;
  final long startedAt=SystemClock.elapsedRealtime();
  final String url=link.getText().toString().trim(),label=EngineCheckPolicy.sourceLabel(url),engineVersion=SearchDiagnostics.directUrl(url)?installedDirect:installed;
  String rejected=SearchDiagnostics.operationPreflight(url);
  if(!rejected.isEmpty()){recordProbe(label,rejected,0,engineVersion,startedAt);return;}
  if(engineVersion.isEmpty()||"Нет проверенных данных".equals(engineVersion)){
   Toast.makeText(a,"Сначала обновите локальные сведения о движке",Toast.LENGTH_LONG).show();return;
  }
  cancelled=false;probing=true;
  boolean started=a.startEngineProbe(url,()->cancelled||closed,(reason,count,direct)->{
   probing=false;
   if(visible())recordProbe(label,reason,count,engineVersion,startedAt,direct);
  });
  if(!started){probing=false;Toast.makeText(a,"Дождитесь завершения текущего поиска",Toast.LENGTH_SHORT).show();controls();return;}
  ((android.view.inputmethod.InputMethodManager)a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(link.getWindowToken(),0);
  link.clearFocus();probeState.setText("Проверка "+label+"… до 60 секунд.");controls();
 }
 private String releaseComparison(EngineReleaseChannel candidate,String tag){
  String compare=EngineCheckPolicy.updateStatus(installed,tag);
  if(candidate==EngineReleaseChannel.NIGHTLY){
   String relation="newer".equals(compare)?"Номер экспериментальной версии выше установленного.":"ahead".equals(compare)?"Номер установленной версии выше.":"current".equals(compare)?"Номера версий совпадают по сравнению.":"Не удалось сравнить номера версий.";
   return relation+" Совместимость с VidLode не проверена.";
  }
  switch(compare){
   case "newer":return "Доступна более новая стабильная версия. Совместимость с VidLode не проверена.";
   case "current":return "Установлена актуальная стабильная версия по данным этой проверки.";
   case "ahead":return "Установленная версия новее опубликованной стабильной по данным этой проверки.";
   default:return "Сравнить с установленной версией не удалось.";
  }
 }
 private String updateText(EngineReleaseChannel selected){
  EngineReleaseResult last=EngineUpdateStore.attempt(a,selected),known=EngineUpdateStore.success(a,selected);
  StringBuilder out=new StringBuilder("Канал: ").append(selected.label).append("\nУстановлено сейчас: ").append(version(installed));
  if(last==null)out.append("\nНе проверено.");
  else{
   out.append("\nПоследняя попытка: ").append(date(last.checked)).append("\n").append(last.message());
   out.append("\nУстановлено на момент попытки: ").append(version(last.installed));
  }
  if(known!=null){
   boolean fresh=last!=null&&last.success()&&last.checked==known.checked&&last.tag.equals(known.tag);
   out.append(fresh?"\nПоследняя версия по результату проверки: ":"\nПредыдущая подтверждённая версия (данные могут устареть): ").append(known.tag)
    .append("\nОпубликовано: ").append(date(known.published))
    .append("\nМетаданные получены: ").append(date(known.checked));
   if(fresh)out.append("\n").append(releaseComparison(selected,known.tag));
   else out.append("\nТекущая доступность обновления не подтверждена.");
  }
  return out.toString();
 }
 private void renderUpdate(){updateView.setText(updateText(channel));}
 private String updatesReport(){
  return "Выбранный канал проверки: "+channel.label+"\n\n"+updateText(EngineReleaseChannel.STABLE)+"\n\n"+updateText(EngineReleaseChannel.NIGHTLY);
 }
 private void checkUpdate(){
  if(loading||probing||checkingUpdate||exporting||!visible())return;
  checkingUpdate=true;controls();
  final EngineReleaseChannel selected=channel;
  final String engineVersion=installed;
  updateView.setText("Запрос релиза "+selected.label+" на GitHub…");
  final Context context=a.getApplicationContext();
  new Thread(()->{
   EngineReleaseResult checked=EngineUpdateCheck.check(selected,engineVersion);
   boolean saved=checked!=null&&(!checked.persistable()||EngineUpdateStore.save(context,checked));
   a.runOnUiThread(()->{
    checkingUpdate=false;if(!visible())return;
    renderUpdate();controls();
    if(checked==null||!saved)Toast.makeText(a,"Не удалось сохранить результат проверки",Toast.LENGTH_LONG).show();
    else if(!checked.persistable())Toast.makeText(a,checked.message(),Toast.LENGTH_LONG).show();
   });
  },"VidLode-engine-update").start();
 }
 private void saveReport(){
  if(inventory.isEmpty()||loading||probing||checkingUpdate||exporting)return;
  final String payload="VidLode "+BuildConfig.VERSION_NAME+" — сведения о движках\n"+inventory
   +"\n\nДиагностика источников (последние сохранённые результаты)\n"+sourceReport()
   +"\n\nОбновление движка\n"+updatesReport()+"\nРежим обновления: подписанный APK\n";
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
