package ru.home.video;
import android.app.Activity;
import android.os.Bundle;
import android.content.ContentValues;
import android.content.Intent;
import android.provider.MediaStore;
import android.net.Uri;
import android.widget.*;
import android.view.View;
import org.json.*;
import java.io.*;
import java.nio.file.Files;
import java.util.ArrayList;

public class MainActivity extends Activity {
 EditText url; TextView status; Spinner quality; Button inspect,download; ProgressBar progress;
 ArrayList<String> ids=new ArrayList<>(),sizeKinds=new ArrayList<>(); ArrayList<Long> sizes=new ArrayList<>(); String inspected=""; boolean busy=false; String lastError=""; TextView details;
 volatile boolean cancelRequested=false; Button cancel,open,paste; String videoTitle="Видео"; Uri savedUri;
 private final SearchGate searchGate=new SearchGate();
 private android.app.AlertDialog activeSearchDialog;
 private long searchStarted;
 private boolean searchBatch;
 private boolean searchCancelled(int generation){return generation!=searchGeneration||cancelledGeneration==generation||!searchGate.owns(generation);}
 private int beginSearch(boolean batch,int total){
  int generation=++searchGeneration;searchGate.begin(generation);searchStarted=android.os.SystemClock.elapsedRealtime();searchBatch=batch;
  DownloadService.beginSearch();QueueWidget.request(this);DownloadService.logState(this,"search begin batch="+batch+" count="+total);return generation;
 }
 private void finishSearch(int generation,String outcome){
  if(!searchGate.finish(generation))return;
  try{DownloadService.endSearch(getApplicationContext());}
  finally{DownloadService.logState(this,"search finish batch="+searchBatch+" outcome="+outcome+" elapsedMs="+(android.os.SystemClock.elapsedRealtime()-searchStarted));}
 }
 private void cancelSearch(int generation){
  if(!searchGate.owns(generation))return;
  cancelledGeneration=generation;
  boolean batch=searchBatch;android.app.AlertDialog d=activeSearchDialog;activeSearchDialog=null;
  try{setBusy(false);if(d!=null)d.dismiss();if(!batch){emptyResult();result.removeAllViews();status.setTextColor(0xffeeeeee);status.setText("Поиск отменён");result.addView(status);}else Toast.makeText(this,"Пакет отменён, задания не добавлены",Toast.LENGTH_SHORT).show();}
  finally{finishSearch(generation,"cancelled");}
 }
 private void awaitSearchIdle(int generation,long deadline) throws Exception {
  long until=Math.min(deadline,android.os.SystemClock.elapsedRealtime()+SearchGate.DRAIN_MS);
  while(DownloadService.active){
   if(searchCancelled(generation))throw new SearchClient.Failure("cancelled");
   if(android.os.SystemClock.elapsedRealtime()>=until)throw new SearchClient.Failure("queue_busy");
   Thread.sleep(100);
  }
  if(searchCancelled(generation))throw new SearchClient.Failure("cancelled");
 }
 /** The engine center shares the existing search gate; it never creates jobs. */
 interface EngineProbeCompleted {void accept(String reason,int count,String directRecord);}
 boolean startEngineProbe(String link,java.util.function.BooleanSupplier stopped,EngineProbeCompleted completed){
  if(busy||isFinishing()||isDestroyed())return false;
  setBusy(true);final int generation=beginSearch(false,1);
  final long deadline=SearchGate.deadline(android.os.SystemClock.elapsedRealtime(),link);
  java.util.function.BooleanSupplier cancelled=()->stopped.getAsBoolean()||searchCancelled(generation);
  new Thread(()->{
   String reason="extractor_error",directRecord="";int count=0;
   try{
    long until=Math.min(deadline,android.os.SystemClock.elapsedRealtime()+SearchGate.DRAIN_MS);
    while(DownloadService.active){
     if(cancelled.getAsBoolean())throw new SearchClient.Failure("cancelled");
     if(android.os.SystemClock.elapsedRealtime()>=until)throw new SearchClient.Failure("queue_busy");
     Thread.sleep(100);
    }
    if(cancelled.getAsBoolean())throw new SearchClient.Failure("cancelled");
    JSONObject info=SearchClient.inspect(this,link,0,deadline,cancelled,n->{});
    count=info.getJSONArray("formats").length();
    directRecord=DirectHttpDiagnostics.safeRecord(info.optString("directHttp"));
    reason=count>0?"success":"no_formats";
   }catch(Exception e){reason=searchReason(e);directRecord=SearchClient.Failure.direct(e);}
   final String outcome=cancelled.getAsBoolean()?"cancelled":reason;
   final int formats=count;final String diagnostic=directRecord;
   runOnUiThread(()->{
    if(!searchGate.owns(generation))return;
    try{setBusy(false);}finally{finishSearch(generation,outcome);}
    if(!isFinishing()&&!isDestroyed())completed.accept(stopped.getAsBoolean()?"cancelled":outcome,formats,"cancelled".equals(outcome)?"":diagnostic);
   });
  },"VidLode-engine-probe").start();
  return true;
 }
 private String searchReason(Exception error){return error instanceof SearchClient.Failure?((SearchClient.Failure)error).reason:"extractor_error";}
 @Override public void onCreate(Bundle b){CrashDiagnostics.install(this);super.onCreate(b); CacheManager.get(this); if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
 buildAddScreen();
 installManager();sync();boolean shortcut=shortcut(getIntent());PartialCleanup.request(this);if(!shortcut&&!DownloadService.engaged(this)){if(QueueStore.prefs(this).getBoolean("autoResume",false)&&!QueueStore.paused(this)&&!QueueStore.jobs(this).isEmpty()){DownloadService.requestStart(this);}}receiveShare(getIntent()); }
 ScrollView addScreen; LinearLayout result; Button erase; boolean adding=false; volatile int searchGeneration=0; volatile int cancelledGeneration=-1;
 android.graphics.drawable.GradientDrawable rounded(int color){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(12));return d;}
 void buildAddScreen(){
 addScreen=new ScrollView(this);addScreen.setFillViewport(true);LinearLayout l=new LinearLayout(this);l.setOrientation(1);addScreen.addView(l);
 TextView title=header("Добавить видео");l.addView(title);
 LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(16),dp(16),dp(16),dp(16));l.addView(body,new LinearLayout.LayoutParams(-1,0,1));TextView sites=text("VK Видео · RUTUBE · OK.RU · Vimeo · TikTok · HTTPS MP4",14);sites.setTextColor(0xffaaaaaa);body.addView(sites);
 LinearLayout field=new LinearLayout(this);field.setGravity(android.view.Gravity.CENTER_VERTICAL);field.setBackground(rounded(0xff282828));LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.topMargin=dp(18);body.addView(field,fp);TextView link=text("",22);link.setPadding(dp(12),0,dp(8),0);android.graphics.drawable.Drawable chain=getDrawable(R.drawable.ui_search).mutate();chain.setBounds(0,0,dp(24),dp(24));link.setCompoundDrawables(chain,null,null,null);field.addView(link);url=new EditText(this);url.setSingleLine(true);url.setInputType(17);url.setHint("Вставьте ссылку на видео");url.setTextSize(16);url.setBackgroundColor(android.graphics.Color.TRANSPARENT);field.addView(url,new LinearLayout.LayoutParams(0,dp(54),1));erase=new Button(this);erase.setText("×");erase.setTextSize(22);erase.setContentDescription("Очистить ссылку");erase.setBackgroundColor(android.graphics.Color.TRANSPARENT);field.addView(erase,new LinearLayout.LayoutParams(dp(48),dp(54)));erase.setOnClickListener(v->url.setText(""));
 LinearLayout actions=new LinearLayout(this);body.addView(actions);paste=styled("Вставить ссылку",R.drawable.ui_clipboard);inspect=styled("Найти видео",R.drawable.ui_search);for(Button b:new Button[]{paste,inspect}){b.setBackgroundColor(android.graphics.Color.TRANSPARENT);actions.addView(b,new LinearLayout.LayoutParams(0,dp(100),1));}inspect.setTextColor(new android.content.res.ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xff666666,0xff80b82d}));inspect.setCompoundDrawableTintList(inspect.getTextColors());paste.setOnClickListener(v->{android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(c.hasPrimaryClip())url.setText(c.getPrimaryClip().getItemAt(0).coerceToText(this));});inspect.setOnClickListener(v->lookup());
 categoryChoice=styled("Категория: Без категории",R.drawable.ui_folder);categoryChoice.setSingleLine(true);categoryChoice.setEllipsize(android.text.TextUtils.TruncateAt.END);body.addView(categoryChoice,new LinearLayout.LayoutParams(-1,-2));categoryChoice.setOnClickListener(v->chooseAddCategory(this::refreshAddCategory));refreshAddCategory();
 View line=new View(this);line.setBackgroundColor(0xff383838);body.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));result=new LinearLayout(this);result.setOrientation(1);result.setGravity(android.view.Gravity.CENTER);result.setMinimumHeight(dp(120));body.addView(result,new LinearLayout.LayoutParams(-1,-2));
 status=text("",16);status.setGravity(android.view.Gravity.CENTER);details=text("",14);details.setGravity(android.view.Gravity.CENTER);progress=new ProgressBar(this);progress.setIndeterminate(true);quality=new Spinner(this,Spinner.MODE_DIALOG);quality.setPrompt("Формат и качество");download=styled("Скачать",R.drawable.ic_download);download.setBackground(rounded(0xff80b82d));download.setTextColor(0xff181818);download.setCompoundDrawableTintList(download.getTextColors());download.setOnClickListener(v->save());cancel=styled("Отменить поиск",R.drawable.ui_close);cancel.setOnClickListener(v->cancelSearch(searchGeneration));
 url.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){if(!retryRecordId.isEmpty()){retryRecordId="";retryFormat="";retrySubtitle="";refreshAddCategory();}if(!busy)emptyResult();}public void afterTextChanged(android.text.Editable e){}});emptyResult(); }
 void emptyResult(){subtitleOptions.clear();selectedSubtitle="";subtitleMissing=false;ids.clear();sizes.clear();sizeKinds.clear();inspected="";result.removeAllViews();result.setGravity(android.view.Gravity.CENTER);ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ui_film);icon.setColorFilter(0xff606060);result.addView(icon,new LinearLayout.LayoutParams(dp(40),dp(40)));TextView hint=text("Здесь появится информация о видео после поиска",14);hint.setGravity(android.view.Gravity.CENTER);hint.setTextColor(0xff888888);hint.setPadding(0,dp(12),0,0);result.addView(hint);}
 void showAdd(){if(library!=null)library.setVisible(false);adding=true;settings=false;manager.setVisibility(View.GONE);formView.setVisibility(View.GONE);addScreen.setVisibility(View.VISIBLE);refreshAddCategory();updateNav();}
 @Override protected void onNewIntent(android.content.Intent intent){super.onNewIntent(intent);setIntent(intent);widgetPastePending=false;sync();shortcut(intent);receiveShare(intent);}
 void receiveShare(android.content.Intent intent){
  if(intent==null||!android.content.Intent.ACTION_SEND.equals(intent.getAction()))return;
  CharSequence text=intent.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT);
  intent.setAction(null);intent.removeExtra(android.content.Intent.EXTRA_TEXT);
  
  String candidate=supportedLink(text);
  if(candidate!=null){queueLink(candidate);return;}
  Toast.makeText(this,"Поддерживаемая HTTPS-ссылка не найдена",Toast.LENGTH_LONG).show();
 }
 private static String supportedLink(CharSequence text){
  if(text!=null){java.util.regex.Matcher m=android.util.Patterns.WEB_URL.matcher(text);while(m.find()){
   String candidate=m.group().replaceAll("[.,;!?)]+$", "");
   if(SearchDiagnostics.acceptsSharedLink(candidate))return candidate;
  }}
  return null;
 }
 private boolean widgetPastePending;
 private void pasteFromWidget(){
  if(!widgetPastePending||!hasWindowFocus()||isFinishing()||isDestroyed())return;
  widgetPastePending=false;
  if(busy){Toast.makeText(this,"Дождитесь завершения поиска",Toast.LENGTH_SHORT).show();return;}
  String candidate=null;
  try{
   android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
   android.content.ClipData clip=clipboard==null?null:clipboard.getPrimaryClip();
   if(clip!=null&&clip.getItemCount()>0)candidate=supportedLink(clip.getItemAt(0).getText());
  }catch(RuntimeException e){android.util.Log.w("VidLodeWidget","Clipboard unavailable");}
  if(candidate!=null)url.setText(candidate);
  else Toast.makeText(this,"В буфере обмена нет поддерживаемой HTTPS-ссылки",Toast.LENGTH_LONG).show();
 }
 @Override public void onWindowFocusChanged(boolean focused){
  super.onWindowFocusChanged(focused);
  if(focused)pasteFromWidget();
 }
 void setBusy(boolean b){busy=b;paste.setEnabled(!b);erase.setEnabled(!b);inspect.setEnabled(!b);url.setEnabled(!b);cancel.setEnabled(b);if(categoryChoice!=null)categoryChoice.setEnabled(!b&&retryRecordId.isEmpty());}
 Button categoryChoice;
 String categoryLabel(String id){try{String name=HistoryStore.categoryName(this,id);return name.isEmpty()?"Без категории":name;}catch(RuntimeException e){return "Категория недоступна";}}
 void refreshAddCategory(){
  if(categoryChoice==null)return;
  try{
   String id=retryRecordId.isEmpty()?HistoryStore.lastCategory(this):HistoryStore.recordCategoryId(this,retryRecordId);
   categoryChoice.setText("Категория: "+categoryLabel(id)+(retryRecordId.isEmpty()?"":" (из медиатеки)"));
   categoryChoice.setEnabled(!busy&&retryRecordId.isEmpty());
  }catch(RuntimeException e){categoryChoice.setText("Категории недоступны");categoryChoice.setEnabled(!busy&&retryRecordId.isEmpty());}
 }
 void chooseAddCategory(Runnable changed){
  try{
   CategoryCatalog catalog=HistoryStore.catalog(this);ArrayList<String> ids=new ArrayList<>(),labels=new ArrayList<>();ids.add("");labels.add("Без категории");
   for(java.util.Map.Entry<String,String> entry:catalog.entries().entrySet()){ids.add(entry.getKey());labels.add(entry.getValue());}
   labels.add("Создать категорию…");
   dialog().setTitle("Категория видео").setSingleChoiceItems(labels.toArray(new String[0]),Math.max(0,ids.indexOf(catalog.last())),(d,w)->{
    d.dismiss();if(w==ids.size()){createAddCategory(changed);return;}
    try{HistoryStore.selectCategory(this,ids.get(w));refreshAddCategory();changed.run();}
    catch(RuntimeException e){Toast.makeText(this,"Не удалось сохранить категорию",Toast.LENGTH_LONG).show();}
   }).setNegativeButton("Отмена",null).show();
  }catch(RuntimeException e){Toast.makeText(this,"Не удалось прочитать категории",Toast.LENGTH_LONG).show();}
 }
 void createAddCategory(Runnable changed){
  EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Название категории");
  android.app.AlertDialog d=dialog().setTitle("Новая категория").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Создать",null).create();
  d.show();d.getButton(-1).setOnClickListener(v->{try{HistoryStore.createAndSelectCategory(this,input.getText().toString());refreshAddCategory();changed.run();d.dismiss();}catch(RuntimeException e){input.setError(e.getMessage()==null?"Не удалось создать категорию":e.getMessage());}});
 }
 void logSearchError(String u,String reason,boolean batch,long elapsedMs,int position){
  QueueDiagnostics.log(this,"search failed source="+SearchDiagnostics.sourceUrl(u)+" route="+SearchDiagnostics.routeUrl(u)+" reason="+SearchDiagnostics.kind(reason)+("youtube".equals(SearchDiagnostics.sourceUrl(u))?" jsRuntime="+(new java.io.File(getApplicationInfo().nativeLibraryDir,"libvidlode_qjs.so").canExecute()?"present":"missing"):"")+" batch="+batch+" elapsedMs="+Math.max(0,elapsedMs)+(batch?" index="+position:""));
 }
 private void exportQueueJournal(){
  Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("text/plain");i.putExtra(Intent.EXTRA_TITLE,"queue_diagnostics.txt");
  try{startActivityForResult(i,44);}catch(android.content.ActivityNotFoundException e){Toast.makeText(this,"Нет приложения для сохранения журнала",Toast.LENGTH_LONG).show();}
 }
 private void searchError(String reason,boolean retry){searchError(reason,retry,"");}
 private void searchError(String reason,boolean retry,String directRecord){
  String link=url.getText().toString();String target=SearchDiagnostics.youtubeVideoUrl(link);
  emptyResult();result.removeAllViews();result.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
  LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(14),dp(14),dp(14),dp(14));card.setBackground(rounded(0xff262626));
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.topMargin=dp(12);result.addView(card,cp);
  TextView title=text("source_deferred".equals(reason)?"YouTube приостановлен":"source_removed".equals(reason)?"Источник исключён":SearchDiagnostics.accessRestricted(reason)?"Доступ ограничен":"Не удалось найти видео",18);title.setTypeface(null,android.graphics.Typeface.BOLD);title.setTextColor(0xffe17878);card.addView(title);
  TextView explanation=text(SearchDiagnostics.messageFor(reason,link),15);explanation.setPadding(0,dp(8),0,dp(12));card.addView(explanation);
  String diagnostic=DirectHttpDiagnostics.describe(directRecord);
  if(!diagnostic.isEmpty()){TextView http=text(diagnostic,13);http.setTextIsSelectable(true);card.addView(http);}
  if(!target.isEmpty()){
   if(SearchDiagnostics.accessRestricted(reason)){
    TextView note=text("Вход в браузере не передаёт авторизацию в VidLode.",13);note.setTextColor(0xffbdbdbd);note.setPadding(0,0,0,dp(8));card.addView(note);
   }
   Button access=styled("Открыть видео на YouTube",R.drawable.ui_search);access.setOnClickListener(v->openYouTube(target));card.addView(access);
   Button copy=styled("Копировать ссылку на видео",R.drawable.ui_copy);copy.setOnClickListener(v->{
    android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
    if(clipboard!=null){clipboard.setPrimaryClip(android.content.ClipData.newPlainText("YouTube",target));Toast.makeText(this,"Ссылка скопирована",Toast.LENGTH_SHORT).show();}
   });card.addView(copy);
  }
  if(retry&&!"source_deferred".equals(reason)&&!"source_removed".equals(reason)&&!SearchDiagnostics.accessRestricted(reason)){Button button=styled("Повторить поиск",R.drawable.ui_refresh);button.setOnClickListener(v->lookup());card.addView(button);}
  Button log=styled("Сохранить журнал",R.drawable.ui_document);log.setOnClickListener(v->exportQueueJournal());card.addView(log);
 }
 private void openYouTube(String link){
  String target=link.isEmpty()?"https://www.youtube.com/":SearchDiagnostics.youtubeVideoUrl(link);
  if(target.isEmpty()){Toast.makeText(this,"Некорректная ссылка на видео",Toast.LENGTH_LONG).show();return;}
  Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(target));intent.addCategory(Intent.CATEGORY_BROWSABLE);
  try{startActivity(Intent.createChooser(intent,link.isEmpty()?"Открыть YouTube":"Открыть это видео"));}catch(android.content.ActivityNotFoundException e){Toast.makeText(this,"Нет приложения для открытия YouTube",Toast.LENGTH_LONG).show();}
 }
 void lookup(){
  if(busy)return;String u=url.getText().toString().trim();String reject=SearchDiagnostics.operationPreflight(u);
  if(!reject.isEmpty()){logSearchError(u,reject,false,0,0);searchError(reject,false);return;}
  emptyResult();result.removeAllViews();setBusy(true);final int generation=beginSearch(false,1);final long deadline=SearchGate.deadline(android.os.SystemClock.elapsedRealtime(),u);
  status.setTextColor(0xffeeeeee);status.setText("Поиск видео…");details.setText("Получение информации и доступных форматов");result.addView(progress,new LinearLayout.LayoutParams(dp(48),dp(48)));result.addView(status);result.addView(details);result.addView(cancel);((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(url.getWindowToken(),0);url.clearFocus();
  if(DownloadService.active)details.setText("Ожидание остановки текущей загрузки…");
  new Thread(()->{
   long started=android.os.SystemClock.elapsedRealtime();
   try{
    awaitSearchIdle(generation,deadline);
    JSONObject obj=SearchClient.inspect(this,u,6,deadline,()->searchCancelled(generation),n->{if(!searchCancelled(generation))details.setText(SearchDiagnostics.searchStage(u,n));});
    JSONArray a=obj.getJSONArray("formats");java.util.LinkedHashMap<String,JSONObject> unique=new java.util.LinkedHashMap<>();for(int i=0;i<a.length();i++){JSONObject f=a.getJSONObject(i);String resolution=f.getString("label").split(" · ")[0];String key=resolution.contains(" × ")?resolution.substring(resolution.indexOf(" × ")+3)+"p":resolution;if(f.optBoolean("native"))key="native:"+f.getString("id");JSONObject old=unique.get(key);if(old==null||rankFormat(f)>rankFormat(old))unique.put(key,f);}ArrayList<String> labels=new ArrayList<>(),keys=new ArrayList<>(),kinds=new ArrayList<>();ArrayList<Long> estimates=new ArrayList<>();for(JSONObject f:unique.values()){long bytes=Math.max(0,f.optLong("size",0));String kind=ByteFormat.kind(f.optString("sizeKind"),bytes);labels.add(ByteFormat.label(f.getString("label").replace(" · объединение","").replace(" · проверка дорожек",""),bytes,kind));keys.add(f.getString("id"));estimates.add(bytes);kinds.add(kind);}if(keys.isEmpty())throw new SearchClient.Failure("no_formats");

 runOnUiThread(()->{if(!searchGate.owns(generation))return;try{if(isDestroyed()||isFinishing()||searchCancelled(generation))return;setBusy(false);result.removeAllViews();result.setGravity(android.view.Gravity.CENTER_HORIZONTAL);ids.addAll(keys);sizes.addAll(estimates);sizeKinds.addAll(kinds);inspected=u;videoTitle=obj.optString("title","Видео");inspectedVideoId=obj.optString("videoId");status.setText("Медиа найдено");status.setTextColor(0xff80b82d);result.addView(status);ImageView cover=new ImageView(this);cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setVisibility(View.GONE);result.addView(cover,new LinearLayout.LayoutParams(-1,dp(150)));String thumbnail=obj.optString("thumbnail","");if(thumbnail.startsWith("https://")){CacheManager cache=CacheManager.get(this);long token=cache.generation();new Thread(()->{android.graphics.Bitmap bitmap=cache.searchPreview(thumbnail,token);runOnUiThread(()->{if(bitmap!=null&&token==cache.generation()&&generation==searchGeneration&&u.equals(inspected)&&!isDestroyed()){cover.setImageBitmap(bitmap);cover.setVisibility(View.VISIBLE);}});},"VidLode-preview").start();}TextView videoName=text(videoTitle,18);videoName.setTypeface(null,1);videoName.setPadding(0,dp(12),0,dp(8));result.addView(videoName);int seconds=obj.optInt("duration",0);if(seconds>0)result.addView(text("Продолжительность: "+(seconds/60)+" мин "+(seconds%60)+" с",14));TextView qualityTitle=text("Формат и качество",16);qualityTitle.setPadding(0,dp(16),0,dp(8));result.addView(qualityTitle);quality.setAdapter(new FormatRowAdapter(this,labels));int previous=ids.indexOf(retryFormat);if(previous>=0)quality.setSelection(previous);result.addView(quality,new LinearLayout.LayoutParams(-1,-2));addSubtitleChoice(obj.optJSONArray("subtitles"));LinearLayout.LayoutParams downloadParams=new LinearLayout.LayoutParams(-1,-2);downloadParams.topMargin=dp(12);result.addView(download,downloadParams);}catch(RuntimeException e){setBusy(false);searchError("extractor_error",true);logSearchError(u,"extractor_error",false,android.os.SystemClock.elapsedRealtime()-started,0);}finally{finishSearch(generation,"complete");}});
   }catch(Exception e){
    String reason=searchReason(e);String directRecord=SearchClient.Failure.direct(e);if(!searchCancelled(generation))logSearchError(u,reason,false,android.os.SystemClock.elapsedRealtime()-started,0);
    handler.post(()->{if(!searchGate.owns(generation))return;try{
     if(isDestroyed()||isFinishing()||searchCancelled(generation))return;
     setBusy(false);lastError="Поиск: "+reason;searchError(reason,!reason.equals("collection")&&!reason.equals("unsupported"),directRecord);
    }finally{finishSearch(generation,reason);}});
   }
  },"vidlode-single-search").start();
 }
 Button clear; long seen=-1; boolean attached=false; final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
 final Runnable tick=new Runnable(){public void run(){sync();refreshManager();checkFolderDialog();handler.postDelayed(this,history&&!settings&&!adding?1000:300);}};
 @Override protected void onStart(){super.onStart();QueueWidget.request(this);activityStarted=true;checkStartupFolder();handler.removeCallbacks(tick);handler.post(tick);}
 @Override protected void onDestroy(){cancelledGeneration=searchGeneration;finishSearch(searchGeneration,"destroyed");if(library!=null)library.close();super.onDestroy();}
 @Override protected void onStop(){widgetPastePending=false;activityStarted=false;handler.removeCallbacks(tick);if(library!=null)library.setVisible(false);super.onStop();}
 void sync(){boolean running=DownloadService.active;if(!running&&QueueStore.jobs(this).isEmpty()&&QueueStore.paused(this))QueueStore.resume(this);if(DownloadService.generation!=seen){seen=DownloadService.generation;lastError="";}if(!DownloadService.errorLog.isEmpty())lastError=DownloadService.errorLog;}
 String retryRecordId="", retryFormat="", retrySubtitle="", inspectedVideoId="";
 final ArrayList<String> subtitleOptions=new ArrayList<>();
 String selectedSubtitle="";boolean subtitleMissing=false;
 void addSubtitleChoice(JSONArray available){
  subtitleOptions.clear();subtitleOptions.add("");
  if(available!=null)for(int n=0;n<Math.min(120,available.length());n++){
   String key=available.optString(n);if(SubtitleSpec.parse(key)!=null&&!subtitleOptions.contains(key))subtitleOptions.add(key);
  }
  String wanted=retryRecordId.isEmpty()?QueueStore.prefs(this).getString("lastSubtitle",""):retrySubtitle;
  selectedSubtitle=retryRecordId.isEmpty()?SubtitleSpec.preferred(subtitleOptions,wanted):subtitleOptions.contains(wanted)?wanted:"";
  subtitleMissing=!retryRecordId.isEmpty()&&!wanted.isEmpty()&&!subtitleOptions.contains(wanted);
  Button subtitles=new Button(this);subtitles.setAllCaps(false);subtitles.setText(subtitleMissing?"Субтитры: прежний вариант недоступен":subtitleOptions.size()==1?"Субтитры: не найдены":"Субтитры: "+SubtitleSpec.label(selectedSubtitle));
  subtitles.setEnabled(subtitleOptions.size()>1||subtitleMissing);
  result.addView(subtitles,new LinearLayout.LayoutParams(-1,-2));
  subtitles.setOnClickListener(v->{
   ArrayList<String> labels=new ArrayList<>();for(String key:subtitleOptions)labels.add(SubtitleSpec.label(key));
   dialog().setTitle("Субтитры (отдельный файл)").setSingleChoiceItems(labels.toArray(new String[0]),subtitleMissing?-1:subtitleOptions.indexOf(selectedSubtitle),(d,n)->{
    selectedSubtitle=subtitleOptions.get(n);subtitleMissing=false;subtitles.setText("Субтитры: "+SubtitleSpec.label(selectedSubtitle));
    if(retryRecordId.isEmpty())QueueStore.prefs(this).edit().putString("lastSubtitle",selectedSubtitle).apply();
    d.dismiss();
   }).setNegativeButton("Отмена",null).show();
  });
 }
 void save(){if(busy)return;String u=url.getText().toString().trim();if(!u.equals(inspected)){status.setText("Сначала найдите видео по новой ссылке");return;}int i=quality.getSelectedItemPosition();if(i<0||i>=ids.size())return;if(subtitleMissing){Toast.makeText(this,"Выберите субтитры или скачивание без них",Toast.LENGTH_LONG).show();return;}QueueStore.Job job=new QueueStore.Job(u,ids.get(i),quality.getSelectedItem().toString(),videoTitle);job.subtitle=selectedSubtitle;if(!retryRecordId.isEmpty())job.recordId=retryRecordId;job.videoId=inspectedVideoId;job.estimatedBytes=i<sizes.size()?sizes.get(i):0;job.sizeKind=i<sizeKinds.size()?sizeKinds.get(i):"unknown";try{job.categoryId=retryRecordId.isEmpty()?HistoryStore.lastCategory(this):HistoryStore.recordCategoryId(this,retryRecordId);}catch(RuntimeException e){Toast.makeText(this,"Не удалось прочитать категорию задания",Toast.LENGTH_LONG).show();return;}if(!QueueStore.add(this,job)){Toast.makeText(this,"Видео уже в очереди",Toast.LENGTH_SHORT).show();return;}retryRecordId="";retryFormat="";retrySubtitle="";url.setText("");if(!QueueStore.paused(this))startQueue();showQueue();}
 void startQueue(){if(QueueStore.blocked(this)){QueueStore.resume(this);folderPrompted=false;checkFolderDialog();return;}QueueStore.resume(this);DownloadService.requestStart(this);sync();}
 ScrollView formView,queueScroll; MediaLibrary library; boolean activityStarted=false,switchingSearch=false; String queueQuery="",mediaQuery=""; LinearLayout manager, rows, root; TextView heading; Button toggle; TextView queueTab, historyTab, settingsTab; TextView[] navIcons=new TextView[4]; TextView[] navLabels=new TextView[4]; EditText search; boolean history=false, settings=false; String signature=""; TextView queueSummary; LinearLayout queueControlsBar; int queueFilter=0,queueSort=0; long lastSummaryAt; final java.util.Map<String,ActiveRow> activeRows=new java.util.HashMap<>();
 static final class ActiveRow {final TextView state,metrics,limit;final SpeedGraph graph;final android.graphics.drawable.ClipDrawable fill;ActiveRow(TextView state,TextView metrics,TextView limit,SpeedGraph graph,android.graphics.drawable.ClipDrawable fill){this.state=state;this.metrics=metrics;this.limit=limit;this.graph=graph;this.fill=fill;}}
 int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
 TextView text(String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);return t;}
 Button action(String name,LinearLayout parent,Runnable r){Button b=new Button(this);b.setText(name);parent.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->r.run());return b;}
 void installManager(){root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(0xff191919);setContentView(root);root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets i=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());v.setPadding(i.left,i.top,i.right,i.bottom);return insets;});root.requestApplyInsets();
 manager=new LinearLayout(this);manager.setOrientation(1);root.addView(manager,new LinearLayout.LayoutParams(-1,0,1));LinearLayout top=new LinearLayout(this);top.setGravity(android.view.Gravity.CENTER_VERTICAL);top.setBackgroundColor(0xff272727);top.setPadding(0,0,dp(8),0);manager.addView(top);heading=header("Очередь");top.addView(heading,new LinearLayout.LayoutParams(0,-2,1));Button find=styled("Поиск",R.drawable.ui_search);top.addView(find);search=new EditText(this);search.setSingleLine(true);search.setHint("Поиск по названию");search.setVisibility(View.GONE);manager.addView(search);find.setOnClickListener(v->{search.setVisibility(search.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);if(search.getVisibility()!=View.VISIBLE)search.setText("");});search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){if(!switchingSearch){signature="";refreshManager();}}public void afterTextChanged(android.text.Editable e){}});
 queueControlsBar=new LinearLayout(this);queueControlsBar.setGravity(android.view.Gravity.CENTER_VERTICAL);manager.addView(queueControlsBar);Button filters=styled("Вид",R.drawable.ui_search);Button group=styled("Группа",R.drawable.ui_document);Button batch=styled("Пакет",R.drawable.ui_folder);for(Button b:new Button[]{filters,group,batch})queueControlsBar.addView(b,new LinearLayout.LayoutParams(0,-2,1));filters.setOnClickListener(v->queueViewMenu());group.setOnClickListener(v->groupSelect());batch.setOnClickListener(v->batchDialog());
 queueSummary=text("",13);queueSummary.setPadding(dp(16),dp(8),dp(16),dp(8));manager.addView(queueSummary);
 queueScroll=new ScrollView(this);rows=new LinearLayout(this);rows.setOrientation(1);queueScroll.addView(rows);manager.addView(queueScroll,new LinearLayout.LayoutParams(-1,0,1));library=new MediaLibrary(this);manager.addView(library.view,new LinearLayout.LayoutParams(-1,0,1));library.view.setVisibility(View.GONE);toggle=styled("Пауза",R.drawable.ui_pause);manager.addView(toggle);toggle.setOnClickListener(v->{boolean waiting=DownloadService.searches>0&&DownloadService.resumeAfterSearch;if(QueueRunPolicy.pauseEnabled(DownloadService.engaged(this),waiting,QueueStore.paused(this))){DownloadService.requestPause(this);}else if(!DownloadService.active){QueueStore.resumeAll(this);startQueue();}refreshManager();});
 formView=new ScrollView(this);LinearLayout prefs=new LinearLayout(this);prefs.setOrientation(1);formView.addView(prefs);prefs.addView(header("Настройки"));LinearLayout prefBody=new LinearLayout(this);prefBody.setOrientation(1);prefBody.setPadding(dp(16),dp(16),dp(16),dp(16));prefs.addView(prefBody);prefs=prefBody;folderText=text(folderLabel(),15);prefs.addView(folderText);Button choose=styled("Выбрать папку",R.drawable.ui_folder);prefs.addView(choose);choose.setOnClickListener(v->{android.content.Intent i=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags( android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION|android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,42);});CheckBox auto=new CheckBox(this);auto.setText("Возобновлять загрузки при запуске приложения");auto.setChecked(QueueStore.prefs(this).getBoolean("autoResume",false));auto.setOnCheckedChangeListener((v,checked)->QueueStore.prefs(this).edit().putBoolean("autoResume",checked).apply());prefs.addView(auto);Button limits=styled("Скорость и повторы",R.drawable.ic_download);prefs.addView(limits);limits.setOnClickListener(v->transferSettings());Button slots=styled("Одновременные загрузки",R.drawable.nav_queue);prefs.addView(slots);slots.setOnClickListener(v->parallelSettings());Button automation=styled("Условия автоматической загрузки",R.drawable.nav_settings);prefs.addView(automation);automation.setOnClickListener(v->automationSettings());Button schedule=styled("Расписание загрузок",R.drawable.nav_settings);prefs.addView(schedule);schedule.setOnClickListener(v->scheduleSettings());Button cache=styled("Управление кешем",R.drawable.ui_trash);prefs.addView(cache);cache.setOnClickListener(v->new CacheSettings(this).show());Button widgets=styled("Виджеты",R.drawable.nav_settings);prefs.addView(widgets);widgets.setOnClickListener(v->WidgetAppearance.show(this));Button journal=styled("Сообщить об ошибке",R.drawable.ui_copy);prefs.addView(journal);journal.setOnClickListener(v->reportIssue());Button queueLog=styled("Сохранить журнал очереди",R.drawable.ui_document);prefs.addView(queueLog);queueLog.setOnClickListener(v->exportQueueJournal());Button licenses=styled("Лицензии",R.drawable.ui_document);prefs.addView(licenses);licenses.setOnClickListener(v->showLicenses());Button engines=styled("Движки загрузки",R.drawable.nav_settings);prefs.addView(engines);engines.setOnClickListener(v->EngineCenter.show(this));prefs.addView(text("VidLode " + BuildConfig.VERSION_NAME + "",15));root.addView(formView,new LinearLayout.LayoutParams(-1,0,1));formView.setVisibility(View.GONE);root.addView(addScreen,new LinearLayout.LayoutParams(-1,0,1));addScreen.setVisibility(View.GONE);LinearLayout nav=new LinearLayout(this);nav.setBackgroundColor(0xff292929);nav.setGravity(android.view.Gravity.CENTER_VERTICAL);root.addView(nav,new LinearLayout.LayoutParams(-1,dp(72)));settingsTab=navItem(nav,0,"Настройки",()->{library.setVisible(false);settings=true;adding=false;addScreen.setVisibility(View.GONE);manager.setVisibility(View.GONE);formView.setVisibility(View.VISIBLE);updateNav();});navItem(nav,1,"Добавить",()->showAdd());queueTab=navItem(nav,2,"Очередь",()->showQueue());historyTab=navItem(nav,3,"Медиа",()->selectManager(true));refreshManager();}
 TextView navItem(LinearLayout parent,int index,String label,Runnable click){LinearLayout cell=new LinearLayout(this);cell.setOrientation(1);cell.setGravity(android.view.Gravity.CENTER);parent.addView(cell,new LinearLayout.LayoutParams(0,-1,1));android.util.TypedValue tv=new android.util.TypedValue();getTheme().resolveAttribute(android.R.attr.selectableItemBackground,tv,true);if(tv.resourceId!=0)cell.setBackgroundResource(tv.resourceId);TextView icon=text("",26);icon.setGravity(android.view.Gravity.CENTER);int[] icons={R.drawable.nav_settings,R.drawable.nav_add,R.drawable.nav_queue,R.drawable.nav_done};android.graphics.drawable.Drawable drawable=getDrawable(icons[index]).mutate();drawable.setBounds(0,0,dp(26),dp(26));icon.setCompoundDrawables(null,drawable,null,null);cell.addView(icon,new LinearLayout.LayoutParams(-1,dp(30)));TextView caption=text(label,11);caption.setGravity(android.view.Gravity.CENTER);caption.setSingleLine(true);caption.setEllipsize(android.text.TextUtils.TruncateAt.END);cell.addView(caption,new LinearLayout.LayoutParams(-1,dp(22)));navIcons[index]=icon;navLabels[index]=caption;cell.setContentDescription(label);cell.setOnClickListener(v->click.run());return caption;}
 
 static String mb(long bytes){return ByteFormat.size(bytes);}
 static String rate(double bytes){return ByteFormat.rate(bytes);}
 static String elapsed(long ms){long s=Math.max(0,ms/1000);return String.format(java.util.Locale.US,"%02d:%02d:%02d",s/3600,s/60%60,s%60);}
 String metricLine(DownloadMetrics.Snapshot m,boolean live){
  String size=m.total>0?"≈ "+mb(m.total):"неизвестно";
  String rest=m.remaining()>=0?"≈ "+mb(m.remaining()):"—";
  String progress=m.percent()>=0?"≈ "+m.percent()+"%":"—";
  String eta=live&&m.remaining()>=0&&m.speed>0?"≈ "+elapsed((long)(m.remaining()*1000.0/m.speed)):"—";
  return (live?"Сейчас: "+rate(m.speed)+" · ETA: "+eta+"\n":"")+"Получено: "+mb(m.loaded)+" / "+size+" · "+progress+"\nОсталось: "+rest+" · Время: "+elapsed(m.elapsed)+"\nСредняя (оценка): "+rate(m.average())+" · Пик: "+rate(m.peak)+"\nПовторные попытки: "+m.retries;
 }
 void updateMetricsSummary(ArrayList<QueueStore.Job> jobs){
  if(queueSummary==null)return;
  long loaded=0,total=0;int unknown=0;for(QueueStore.Job job:jobs){DownloadMetrics.Snapshot m=DownloadService.statsFor(this,job);loaded+=m.loaded;long size=m.total>0?m.total:job.estimatedBytes;if(size>0)total+=Math.max(size,m.loaded);else unknown++;}
  String percent=jobs.isEmpty()?"—":unknown==0&&total>0?"≈ "+(int)Math.min(100,loaded*100.0/total)+"%":"не определён";
  queueSummary.setText((DownloadService.waitingRecovery(this)?DownloadService.waitingReason(this)+"\n":"")+(DownloadService.scheduleWaitLabel(this).isEmpty()?"":"Следующее окно: "+DownloadService.scheduleWaitLabel(this)+"\n")+(DownloadService.slotDrainCount()>0?"Освобождаются слоты: "+DownloadService.slotDrainCount()+"\n":"")+"Активных: "+DownloadService.runningCount()+" / "+DownloadService.slots(this)+" · Скорость: "+rate(DownloadService.aggregateSpeed())+"\nВ очереди: "+jobs.size()+" · Прогресс: "+percent+"\nПолучено: "+mb(loaded)+" · Известный объём: ≈ "+mb(total)+(unknown>0?"\nБез размера: "+unknown:""));
 }
 void showHistoryMetrics(JSONObject j){StatsScreen.history(this,j);}
 void showQueueMetrics(QueueStore.Job job){StatsScreen.queue(this,job);}
 ArrayList<QueueStore.Job> displayJobs(ArrayList<QueueStore.Job> jobs,boolean running){
  ArrayList<QueueStore.Job> view=new ArrayList<>(jobs);view.sort((a,b)->Boolean.compare(DownloadService.isRunning(b.taskId),DownloadService.isRunning(a.taskId)));int start=0;while(start<view.size()&&DownloadService.isRunning(view.get(start).taskId))start++;
  if(queueSort==1)view.subList(start,view.size()).sort((a,b)->Integer.compare(b.priority,a.priority));
  if(queueSort==2)view.subList(start,view.size()).sort((a,b)->a.title.compareToIgnoreCase(b.title));
  if(queueSort==3)view.subList(start,view.size()).sort((a,b)->Long.compare(b.estimatedBytes,a.estimatedBytes));
  return view;
 }
 void queueViewMenu(){
  dialog().setTitle("Отображение очереди").setItems(new String[]{"Фильтр по состоянию","Сортировка списка"},(d,w)->{
   String[] names=w==0?new String[]{"Все","Активные","Ожидающие","На паузе"}:new String[]{"Порядок очереди","По приоритету","По названию","По размеру"};
   dialog().setTitle(w==0?"Фильтр":"Сортировка (только отображение)").setSingleChoiceItems(names,w==0?queueFilter:queueSort,(q,i)->{if(w==0)queueFilter=i;else queueSort=i;q.dismiss();signature="";refreshManager();}).setNegativeButton("Отмена",null).show();
  }).setNegativeButton("Отмена",null).show();
 }
 EditText numberField(int value){EditText input=new EditText(this);input.setSingleLine(true);input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);input.setText(Integer.toString(value));return input;}
 void transferSettings(){
  LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(20),dp(8),dp(20),dp(8));
  p.addView(text("Общий лимит, КиБ/с (0 — без ограничения)",14));EditText rateInput=numberField(QueueStore.prefs(this).getInt("globalRateKiB",0));p.addView(rateInput);
  p.addView(text("Повторы HTTP и фрагментов, 0–20",14));EditText retryInput=numberField(QueueStore.prefs(this).getInt("mediaRetries",10));p.addView(retryInput);
  p.addView(text("Лимит скорости меняется во время загрузки. Число повторов применяется при следующем запуске задания.",12));
  android.app.AlertDialog d=dialog().setTitle("Скорость и повторы").setView(p).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
  d.show();d.getButton(-1).setOnClickListener(v->{try{int rate=Integer.parseInt(rateInput.getText().toString()),retries=Integer.parseInt(retryInput.getText().toString());if(rate<0||rate>102400||retries<0||retries>20)throw new NumberFormatException();if(!QueueStore.setTransferSettings(this,rate,retries))throw new IllegalStateException();d.dismiss();signature="";refreshManager();Toast.makeText(this,"Лимит скорости обновлён",Toast.LENGTH_SHORT).show();}catch(Exception e){Toast.makeText(this,"Лимит 0–102400 КиБ/с, повторы 0–20",Toast.LENGTH_LONG).show();}});
 }
 void jobRateDialog(QueueStore.Job job){
  EditText input=numberField(job.rateKiB);
  android.app.AlertDialog d=dialog().setTitle("Лимит задания, КиБ/с").setMessage("0 — использовать общий лимит. Изменение действует и во время скачивания. Общий предел не превышается.").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
  d.show();d.getButton(-1).setOnClickListener(v->{try{int rate=Integer.parseInt(input.getText().toString());if(rate<0||rate>102400)throw new NumberFormatException();if(!QueueStore.setRate(this,job.taskId,rate)){Toast.makeText(this,"Задание уже удалено",Toast.LENGTH_SHORT).show();}d.dismiss();signature="";refreshManager();}catch(Exception e){Toast.makeText(this,"Введите 0–102400",Toast.LENGTH_SHORT).show();}});
 }
 void groupSelect(){
  try{
   ArrayList<QueueStore.Job> pending=QueueStore.jobs(this);pending.removeIf(job->DownloadService.isRunning(job.taskId));
   QueueDiagnostics.log(this,"group dialog open count="+pending.size());
   if(pending.isEmpty()){Toast.makeText(this,"Нет ожидающих заданий",Toast.LENGTH_SHORT).show();return;}
   ArrayList<String> candidates=new ArrayList<>();for(QueueStore.Job job:pending)candidates.add(job.taskId);
   GroupSelection selection=new GroupSelection(candidates);
   LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(16),dp(4),dp(16),dp(4));
   TextView count=text("",14);panel.addView(count);
   LinearLayout controls=new LinearLayout(this);
   Button all=new Button(this),none=new Button(this);all.setText("Выбрать все");none.setText("Снять выделение");all.setAllCaps(false);none.setAllCaps(false);
   controls.addView(all,new LinearLayout.LayoutParams(0,-2,1));controls.addView(none,new LinearLayout.LayoutParams(0,-2,1));panel.addView(controls);
   ListView list=new ListView(this);SafeDialogBuilder.hideScrollBars(list);
   list.setDividerHeight(dp(1));
   int height=Math.max(dp(72),Math.min(dp(300),getResources().getDisplayMetrics().heightPixels/3));
   panel.addView(list,new LinearLayout.LayoutParams(-1,height));
   android.app.AlertDialog d=dialog().setTitle("Групповой выбор").setView(panel).setNegativeButton("Отмена",null).setPositiveButton("Действие",null).create();
   Runnable update=()->{count.setText("Выбрано: "+selection.count()+" / "+selection.total());Button next=d.getButton(-1);if(next!=null)next.setEnabled(selection.count()>0);all.setEnabled(selection.count()<selection.total());none.setEnabled(selection.count()>0);};
   BaseAdapter adapter=new BaseAdapter(){
    public int getCount(){return pending.size();}
    public Object getItem(int position){return pending.get(position);}
    public long getItemId(int position){return position;}
    public View getView(int position,View convertView,android.view.ViewGroup parent){
     CheckBox check=convertView instanceof CheckBox?(CheckBox)convertView:new CheckBox(MainActivity.this);
     QueueStore.Job job=pending.get(position);
     check.setOnCheckedChangeListener(null);check.setText(job.title);check.setTextSize(15);check.setMinHeight(dp(48));check.setPadding(dp(4),dp(6),dp(4),dp(6));check.setChecked(selection.contains(job.taskId));
     check.setOnCheckedChangeListener((button,checked)->{selection.set(job.taskId,checked);update.run();});return check;
    }
   };
   list.setAdapter(adapter);
   all.setOnClickListener(v->{selection.selectAll();adapter.notifyDataSetChanged();update.run();});
   none.setOnClickListener(v->{selection.clear();adapter.notifyDataSetChanged();update.run();});
   d.show();update.run();
   d.getButton(-1).setOnClickListener(v->{try{
    java.util.Set<String> ids=eligibleGroup(selection.snapshot());
    if(ids.isEmpty()){Toast.makeText(this,"Нет доступных выбранных заданий",Toast.LENGTH_SHORT).show();d.dismiss();return;}
    d.dismiss();groupActions(ids);
   }catch(RuntimeException e){groupFailure(e);}});
  }catch(RuntimeException e){groupFailure(e);}
 }
 java.util.Set<String> eligibleGroup(java.util.Set<String> selected){
  ArrayList<String> available=new ArrayList<>();for(QueueStore.Job job:QueueStore.jobs(this))if(!DownloadService.isRunning(job.taskId))available.add(job.taskId);
  return GroupSelection.eligible(selected,available);
 }
 void groupFailure(RuntimeException error){
  QueueDiagnostics.log(this,"group UI/action failed "+CrashReport.format(error,true));
  Toast.makeText(this,"Не удалось выполнить групповую операцию. Сохраните журнал очереди.",Toast.LENGTH_LONG).show();
 }
 void groupActions(java.util.Set<String> selected){
  dialog().setTitle("Выбрано: "+selected.size()).setItems(new String[]{"Высокий приоритет","Обычный приоритет","Низкий приоритет","Приостановить","Снять индивидуальную паузу","Удалить"},(a,action)->{
   try{
    java.util.Set<String> ids=eligibleGroup(selected);
    if(ids.isEmpty()){Toast.makeText(this,"Нет доступных выбранных заданий",Toast.LENGTH_SHORT).show();return;}
    if(action==5){if(DownloadService.active||DownloadService.searches>0){Toast.makeText(this,"Сначала остановите очередь и поиск",Toast.LENGTH_LONG).show();return;}
     dialog().setTitle("Удалить выбранные задания?").setMessage("Незавершённые файлы выбранных заданий будут удалены.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(q,x)->{try{groupDelete(eligibleGroup(ids));}catch(RuntimeException e){groupFailure(e);}}).show();
    }else{int count=QueueStore.groupUpdate(this,ids,action<3?0:action==3?1:2,2-action);if(action==4&&!QueueStore.paused(this))startQueue();else DownloadService.settingsChanged(this);Toast.makeText(this,"Обновлено: "+count,Toast.LENGTH_SHORT).show();signature="";refreshManager();}
   }catch(RuntimeException e){groupFailure(e);}
  }).setNegativeButton("Отмена",null).show();
 }
 void groupDelete(java.util.Set<String> ids){
  if(DownloadService.active||DownloadService.searches>0){Toast.makeText(this,"Сначала остановите очередь и поиск",Toast.LENGTH_LONG).show();return;}
  int deleted=0,failed=0;for(QueueStore.Job job:QueueStore.jobs(this))if(ids.contains(job.taskId)){try{QueueStore.removeWithPartial(this,job);deleted++;}catch(Exception e){failed++;lastError=android.util.Log.getStackTraceString(e);}}DownloadService.settingsChanged(this);
  Toast.makeText(this,"Удалено: "+deleted+"; ошибок: "+failed,Toast.LENGTH_LONG).show();signature="";refreshManager();
 }
 void batchDialog(){
  if(busy){Toast.makeText(this,"Дождитесь окончания поиска",Toast.LENGTH_SHORT).show();return;}
  String initialCategory;try{initialCategory=HistoryStore.lastCategory(this);}catch(RuntimeException e){Toast.makeText(this,"Не удалось прочитать категории",Toast.LENGTH_LONG).show();return;}
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(16),0,dp(16),dp(8));panel.setFocusableInTouchMode(true);
  TextView hint=text("По одной ссылке на строку. Видео со звуком; MP4 в приоритете. Прямой HTTPS MP4 — исходный файл, в том числе по ссылке без расширения.",13);panel.addView(hint,new LinearLayout.LayoutParams(-1,-2));
  Button batchCategory=styled("Категория: "+categoryLabel(initialCategory),R.drawable.ui_folder);batchCategory.setSingleLine(true);batchCategory.setEllipsize(android.text.TextUtils.TruncateAt.END);panel.addView(batchCategory,new LinearLayout.LayoutParams(-1,-2));batchCategory.setOnClickListener(v->chooseAddCategory(()->batchCategory.setText("Категория: "+categoryLabel(HistoryStore.lastCategory(this)))));
  TextView count=text(QueueControls.batchCountLabel(0),13);panel.addView(count,new LinearLayout.LayoutParams(-1,-2));
  EditText input=new EditText(this);input.setHint("https://...\nhttps://...");input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);input.setSingleLine(false);input.setHorizontallyScrolling(false);input.setLines(5);input.setGravity(android.view.Gravity.TOP|android.view.Gravity.START);input.setTextSize(15);SafeDialogBuilder.hideScrollBars(input);input.setContentDescription("Ссылки для пакетного поиска");panel.addView(input,new LinearLayout.LayoutParams(-1,-2));
  // The text editor scrolls independently; a second scroll area keeps the rest reachable
  // even in an unusually short window (landscape/DeX or an open keyboard).
  ScrollView content=new ScrollView(this);SafeDialogBuilder.hideScrollBars(content);content.setFillViewport(false);content.addView(panel,new ScrollView.LayoutParams(-1,-2));
  input.setOnTouchListener((v,event)->{int action=event.getActionMasked();if(action==android.view.MotionEvent.ACTION_DOWN)v.getParent().requestDisallowInterceptTouchEvent(true);else if(action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL)v.getParent().requestDisallowInterceptTouchEvent(false);return false;});
  android.app.AlertDialog d=dialog().setTitle("Пакет ссылок").setView(content).setNegativeButton("Отмена",null).setPositiveButton("Найти и добавить",null).create();
  if(d.getWindow()!=null)d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);panel.requestFocus();d.show();
  Runnable updateCount=()->{int n=QueueControls.links(input.getText().toString()).size();count.setText(QueueControls.batchCountLabel(n));count.setTextColor(n>QueueControls.MAX_BATCH_LINKS?0xffef5350:0xffbdbdbd);d.getButton(-1).setEnabled(QueueControls.batchAllowed(n));};
  input.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(android.text.Editable e){updateCount.run();}});updateCount.run();
  d.getButton(-1).setOnClickListener(v->{ArrayList<String> links=QueueControls.links(input.getText().toString());if(!QueueControls.batchAllowed(links.size())){updateCount.run();return;}String selectedCategory;try{selectedCategory=HistoryStore.lastCategory(this);}catch(RuntimeException e){Toast.makeText(this,"Не удалось прочитать категории",Toast.LENGTH_LONG).show();return;}d.dismiss();batchLookup(links,selectedCategory);});
 }
 void batchLookup(ArrayList<String> links,String selectedCategory){
  if(busy)return;setBusy(true);final int generation=beginSearch(true,links.size());
  final android.app.AlertDialog progressDialog=dialog().setTitle("Пакетный поиск").setMessage("Подготовка…").setNegativeButton("Отменить",null).setCancelable(false).create();
  activeSearchDialog=progressDialog;progressDialog.show();progressDialog.getButton(-2).setOnClickListener(v->cancelSearch(generation));
  new Thread(()->{
   ArrayList<QueueStore.Job> found=new ArrayList<>();java.util.LinkedHashMap<String,Integer> failures=new java.util.LinkedHashMap<>();ArrayList<String> failedItems=new ArrayList<>();String terminal="success";boolean youtubeBlocked=false;
   try{
    if(links.stream().anyMatch(link->SearchDiagnostics.operationPreflight(link).isEmpty()))awaitSearchIdle(generation,SearchGate.deadline(android.os.SystemClock.elapsedRealtime()));
    for(int i=0;i<links.size()&&!searchCancelled(generation);i++){
     final int position=i+1;long started=android.os.SystemClock.elapsedRealtime();String u=links.get(i);
     handler.post(()->{if(!isDestroyed()&&!searchCancelled(generation))progressDialog.setMessage("Обработка "+position+" из "+links.size());});
     try{
      if(SearchDiagnostics.skipYouTubeAfterVerification(youtubeBlocked,u))throw new SearchClient.Failure("youtube_skipped");
      JSONObject info=SearchClient.inspect(this,u,1,SearchGate.deadline(started,u),()->searchCancelled(generation),n->{if(!searchCancelled(generation))progressDialog.setMessage("Обработка "+position+" из "+links.size()+" · "+SearchDiagnostics.searchStage(u,n));});
      if(searchCancelled(generation))break;
      JSONArray fs=info.getJSONArray("formats");if(fs.length()==0)throw new SearchClient.Failure("no_formats");JSONObject format=null;for(int k=0;k<fs.length();k++){JSONObject candidate=fs.getJSONObject(k);if("av".equals(candidate.optString("kind","av"))||("direct".equals(candidate.optString("kind"))&&SearchDiagnostics.directUrl(u))){format=candidate;break;}}if(format==null)throw new SearchClient.Failure("no_full_video");
      QueueStore.Job job=new QueueStore.Job(u,format.getString("id"),format.getString("label"),info.optString("title","Видео"));job.videoId=info.optString("videoId");job.estimatedBytes=Math.max(0,format.optLong("size",0));job.sizeKind=ByteFormat.kind(format.optString("sizeKind"),job.estimatedBytes);job.categoryId=selectedCategory;found.add(job);
     }catch(Exception e){if(searchCancelled(generation))break;String reason=searchReason(e);if("bot_verification".equals(reason)&&"youtube".equals(SearchDiagnostics.sourceUrl(u)))youtubeBlocked=true;failures.merge(reason,1,Integer::sum);failedItems.add("№ "+position+" · "+SearchDiagnostics.sourceUrl(u)+" / "+SearchDiagnostics.routeUrl(u)+" — "+SearchDiagnostics.messageFor(reason,u));logSearchError(u,reason,true,android.os.SystemClock.elapsedRealtime()-started,position);}
    }
   }catch(Exception e){terminal=searchReason(e);}
   finally{
    final String outcome=terminal;
    handler.post(()->{
     if(!searchGate.owns(generation))return;
     try{
      if(isDestroyed()||isFinishing()||searchCancelled(generation))return;
      setBusy(false);activeSearchDialog=null;progressDialog.dismiss();
      if(!outcome.equals("success")){Toast.makeText(this,SearchDiagnostics.message(outcome),Toast.LENGTH_LONG).show();return;}
      int added=0,duplicates=0,errors=0;for(int n:failures.values())errors+=n;
      for(QueueStore.Job job:found){if(QueueStore.add(this,job))added++;else duplicates++;}
      if(added>0&&!QueueStore.paused(this))startQueue();
      String summary="Добавлено: "+added+"; дубликаты: "+duplicates+"; ошибки: "+errors;
      showQueue();
      if(errors>0){
       StringBuilder report=new StringBuilder(summary);
       for(String item:failedItems)report.append("\n\n").append(item);
       dialog().setTitle("Результат пакетного поиска").setMessage(report.toString()).setPositiveButton("Закрыть",null).show();
      }else Toast.makeText(this,summary,Toast.LENGTH_LONG).show();
     }catch(Exception e){lastError=android.util.Log.getStackTraceString(e);Toast.makeText(this,"Ошибка пакетного добавления",Toast.LENGTH_LONG).show();}
     finally{int errorCount=0;for(int n:failures.values())errorCount+=n;
      QueueDiagnostics.log(this,"batch result found="+found.size()+" errors="+errorCount+" requested="+links.size());
      finishSearch(generation,SearchDiagnostics.batchOutcome(outcome,found.size(),errorCount));}
    });
   }
  },"vidlode-batch-search").start();
 }

 String queueFormatLabel(QueueStore.Job job){
  DownloadMetrics.Snapshot m=DownloadService.statsFor(this,job);long size=m.total>0?m.total:job.estimatedBytes;
  return ByteFormat.label(job.label,size,size==job.estimatedBytes?job.sizeKind:"estimate");
 }
 String limitLabel(QueueStore.Job job,DownloadService.Worker worker){
  long bytes=worker==null?(long)QueueControls.effectiveRate(QueueStore.prefs(this).getInt("globalRateKiB",0),job.rateKiB)*1024:worker.rateBytes();
  return "Лимит: "+(bytes==0?"без ограничения":ByteFormat.rate(bytes))+(job.rateKiB>0?" · индивидуальный: "+ByteFormat.limit(job.rateKiB):"");
 }
 void automationSettings(){
  android.content.SharedPreferences prefs=QueueStore.prefs(this);
  ScrollView scroll=new ScrollView(this);
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(16),dp(8),dp(16),dp(12));scroll.addView(panel);
  CheckBox wifi=new CheckBox(this);wifi.setText("Только Wi-Fi");wifi.setChecked(prefs.getBoolean(DownloadService.WIFI_ONLY,false));panel.addView(wifi);
  CheckBox power=new CheckBox(this);power.setText("Только при подключённом питании");power.setChecked(prefs.getBoolean(DownloadService.POWER_ONLY,false));panel.addView(power);
  CheckBox battery=new CheckBox(this);battery.setText("Минимальный заряд аккумулятора");battery.setChecked(prefs.getBoolean(DownloadService.BATTERY_MIN_ENABLED,false));panel.addView(battery);
  int previous=AutomationPolicy.minBattery(prefs.getInt(DownloadService.BATTERY_MIN,AutomationPolicy.DEFAULT_MIN_BATTERY));
  TextView minimumLabel=text("Заряд не ниже "+previous+"%",15);panel.addView(minimumLabel);
  SeekBar minimum=new SeekBar(this);minimum.setMin(1);minimum.setMax(100);minimum.setProgress(previous);
  minimum.setContentDescription("Минимальный заряд аккумулятора, проценты");
  minimum.setEnabled(battery.isChecked());panel.addView(minimum);
  battery.setOnCheckedChangeListener((v,checked)->minimum.setEnabled(checked));
  minimum.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   @Override public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){minimumLabel.setText("Заряд не ниже "+progress+"%");}
   @Override public void onStartTrackingTouch(SeekBar bar){}
   @Override public void onStopTrackingTouch(SeekBar bar){}
  });
  panel.addView(text("При нарушении любого включённого условия загрузки переходят в ожидание. Если задан минимальный заряд, правило действует и при подключённом питании. При достижении порога загрузки возобновляются, если остальные условия выполнены. Поиск видео не ограничивается. Возобновление происходит при работающей службе очереди; ручная пауза сохраняется.",13));
  android.app.AlertDialog d=dialog().setTitle("Условия загрузки").setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
  d.show();d.getButton(-1).setOnClickListener(v->{
   int threshold=AutomationPolicy.minBattery(minimum.getProgress());
   if(!prefs.edit().putBoolean(DownloadService.WIFI_ONLY,wifi.isChecked()).putBoolean(DownloadService.POWER_ONLY,power.isChecked())
       .putBoolean(DownloadService.BATTERY_MIN_ENABLED,battery.isChecked()).putInt(DownloadService.BATTERY_MIN,threshold).commit()){
    Toast.makeText(this,"Не удалось сохранить настройки",Toast.LENGTH_SHORT).show();return;
   }
   QueueDiagnostics.log(this,"automation settings wifiOnly="+wifi.isChecked()+" powerOnly="+power.isChecked()+" batteryMinimum="+battery.isChecked()+" threshold="+threshold);
   DownloadService.settingsChanged(this);QueueWidget.request(this);signature="";refreshManager();d.dismiss();
  });
 }
 String scheduleTime(int minute){return String.format(java.util.Locale.ROOT,"%02d:%02d",minute/60,minute%60);}
 void scheduleSettings(){
  android.content.SharedPreferences prefs=QueueStore.prefs(this);
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(16),dp(8),dp(16),dp(12));
  ScrollView scroll=new ScrollView(this);scroll.addView(panel);
  CheckBox enabled=new CheckBox(this);enabled.setText("Загружать по расписанию");enabled.setChecked(prefs.getBoolean(ScheduleController.ENABLED,false));panel.addView(enabled);
  final int[] times={prefs.getInt(ScheduleController.START,SchedulePolicy.DEFAULT_START),prefs.getInt(ScheduleController.END,SchedulePolicy.DEFAULT_END)};
  if(times[0]<0||times[0]>=1440)times[0]=SchedulePolicy.DEFAULT_START;
  if(times[1]<0||times[1]>=1440)times[1]=SchedulePolicy.DEFAULT_END;
  LinearLayout timeRow=new LinearLayout(this);panel.addView(timeRow);
  Button start=styled("Начало: "+scheduleTime(times[0]),R.drawable.ui_document),end=styled("Конец: "+scheduleTime(times[1]),R.drawable.ui_document);
  timeRow.addView(start,new LinearLayout.LayoutParams(0,-2,1));timeRow.addView(end,new LinearLayout.LayoutParams(0,-2,1));
  Button[] timeButtons={start,end};String[] prefixes={"Начало: ","Конец: "};
  for(int i=0;i<2;i++){final int index=i;timeButtons[i].setOnClickListener(v->new android.app.TimePickerDialog(this,(view,hour,minute)->{
   times[index]=hour*60+minute;timeButtons[index].setText(prefixes[index]+scheduleTime(times[index]));
  },times[index]/60,times[index]%60,true).show());}
  panel.addView(text("Дни начала загрузки",15));
  String[] names={"Пн","Вт","Ср","Чт","Пт","Сб","Вс"};CheckBox[] days=new CheckBox[7];int mask=prefs.getInt(ScheduleController.DAYS,SchedulePolicy.ALL_DAYS);
  LinearLayout row=null;
  for(int i=0;i<7;i++){
   if(i==0||i==4){row=new LinearLayout(this);panel.addView(row);}
   CheckBox day=new CheckBox(this);day.setText(names[i]);day.setChecked((mask&(1<<i))!=0);days[i]=day;row.addView(day,new LinearLayout.LayoutParams(0,-2,1));
  }
  panel.addView(text("Если конец раньше начала, окно продолжается после полуночи. Действуют также ограничения Wi-Fi, питания и заряда аккумулятора. Вне окна загрузки ожидают; ручная пауза имеет приоритет.",13));
  if(android.os.Build.VERSION.SDK_INT>=31){
   Button permission=styled(ScheduleController.permitted(this)?"Точное расписание разрешено":"Разрешить точное расписание",R.drawable.nav_settings);panel.addView(permission);
   permission.setOnClickListener(v->{
    if(ScheduleController.permitted(this)){Toast.makeText(this,"Разрешение уже предоставлено",Toast.LENGTH_SHORT).show();return;}
    try{startActivity(new android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}
    catch(RuntimeException e){Toast.makeText(this,"Разрешите «Будильники и напоминания» в системных настройках",Toast.LENGTH_LONG).show();}
   });
  }
  panel.addView(text("С разрешением Android очередь может ожидать без активной службы. Без разрешения расписание работает, пока служба запущена; в энергосбережении возможны задержки.",12));
  android.app.AlertDialog d=dialog().setTitle("Расписание загрузок").setView(scroll).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
  d.show();d.getButton(-1).setOnClickListener(v->{
   int selected=0;for(int i=0;i<7;i++)if(days[i].isChecked())selected|=1<<i;
   if(!SchedulePolicy.valid(times[0],times[1],selected)){Toast.makeText(this,"Укажите разные время начала и конца и хотя бы один день",Toast.LENGTH_LONG).show();return;}
   if(!prefs.edit().putBoolean(ScheduleController.ENABLED,enabled.isChecked()).putInt(ScheduleController.START,times[0]).putInt(ScheduleController.END,times[1]).putInt(ScheduleController.DAYS,selected).commit()){
    Toast.makeText(this,"Не удалось сохранить расписание",Toast.LENGTH_SHORT).show();return;
   }
   QueueDiagnostics.log(this,"schedule settings enabled="+enabled.isChecked()+" start="+times[0]+" end="+times[1]+" days="+selected);
   DownloadService.settingsChanged(this);QueueWidget.request(this);signature="";refreshManager();d.dismiss();
   if(enabled.isChecked()&&!ScheduleController.permitted(this))Toast.makeText(this,"Без разрешения Android расписание зависит от работающей службы",Toast.LENGTH_LONG).show();
  });
 }
 void parallelSettings(){
  dialog().setTitle("Одновременные загрузки").setSingleChoiceItems(new String[]{"1 (по умолчанию)","2","3","4","5"},DownloadService.slots(this)-1,(d,w)->{
   if(QueueStore.setSlots(this,w+1)){DownloadService.settingsChanged(this);signature="";refreshManager();Toast.makeText(this,"Лимит: "+(w+1)+". Лишние загрузки перейдут в ожидание с сохранением прогресса.",Toast.LENGTH_LONG).show();}
   else Toast.makeText(this,"Не удалось сохранить настройку",Toast.LENGTH_LONG).show();d.dismiss();
  }).setNegativeButton("Отмена",null).show();
 }
 void updateNav(){int selected=settings?0:adding?1:history?3:2;for(int i=0;i<4;i++){if(navLabels[i]==null)continue;int color=i==selected?0xff80b82d:0xffbdbdbd;navLabels[i].setTextColor(color);navIcons[i].setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(color));}queueTab.setText("Очередь ("+QueueStore.jobs(this).size()+")");historyTab.setText("Медиа ("+HistoryStore.count(this)+")");}
 void showManager(){settings=false;adding=false;addScreen.setVisibility(View.GONE);formView.setVisibility(View.GONE);manager.setVisibility(View.VISIBLE);signature="";refreshManager();}
 void selectManager(boolean media){
  widgetPastePending=false;
  if(history!=media){if(history)mediaQuery=search.getText().toString();else queueQuery=search.getText().toString();history=media;
   switchingSearch=true;search.setText(media?mediaQuery:queueQuery);search.setVisibility(search.length()>0?View.VISIBLE:View.GONE);switchingSearch=false;
  }
  showManager();
 }
 void showQueue(){selectManager(false);}
 void line(){View v=new View(this);v.setBackgroundColor(0xff333333);rows.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
 LinearLayout item(){LinearLayout r=new LinearLayout(this);r.setOrientation(1);r.setPadding(dp(12),dp(12),dp(12),dp(12));rows.addView(r);return r;}
 void refreshManager(){if(manager==null||library==null)return;updateNav();if(settings||adding){library.setVisible(false);return;}
 boolean showMedia=history;
 queueScroll.setVisibility(showMedia?View.GONE:View.VISIBLE);library.view.setVisibility(showMedia?View.VISIBLE:View.GONE);
 heading.setText(showMedia?"Медиатека":"Очередь");queueControlsBar.setVisibility(showMedia?View.GONE:View.VISIBLE);
 if(showMedia){toggle.setVisibility(View.GONE);library.refresh(HistoryStore.raw(this),search.getText().toString());library.setVisible(activityStarted);return;}
 library.setVisible(false);
 ArrayList<QueueStore.Job> jobs=QueueStore.jobs(this);boolean running=DownloadService.active,paused=QueueStore.paused(this);toggle.setVisibility(jobs.isEmpty()?View.GONE:View.VISIBLE);boolean waitingSearch=DownloadService.searches>0&&DownloadService.resumeAfterSearch;boolean recovering=DownloadService.waitingRecovery(this);boolean queueRunning=running||waitingSearch||recovering;boolean stopping=running&&paused;toggle.setText(stopping?(DownloadService.anyPublishing()?"Сохранение файла; очередь на паузе":"Приостановка…"):(queueRunning&&!paused?"Приостановить очередь":"Продолжить / повторить"));setIcon(toggle,queueRunning&&!paused||stopping?R.drawable.ui_pause:R.drawable.ui_play);toggle.setEnabled(QueueRunPolicy.pauseEnabled(running||recovering,waitingSearch,paused)||(!running&&!jobs.isEmpty()));String filter=search.getText().toString().toLowerCase(java.util.Locale.ROOT);String sig="queue|"+QueueStore.prefs(this).getString("jobs","[]")+running+paused+DownloadService.generation+filter+"|"+queueFilter+"|"+queueSort+"|"+QueueStore.prefs(this).getInt("globalRateKiB",0)+"|"+DownloadService.slots(this)+"|"+HistoryStore.prefs(this).getString("categoryCatalog","");
 if(!sig.equals(signature)){signature=sig;lastSummaryAt=0;rows.removeAllViews();activeRows.clear();for(QueueStore.Job job:displayJobs(jobs,running)){DownloadService.Worker worker=DownloadService.worker(job.taskId);boolean current=worker!=null;if(!QueueControls.visible(queueFilter,current,job.held,paused)||!job.title.toLowerCase(java.util.Locale.ROOT).contains(filter))continue;LinearLayout r=item();TextView nameView=text((current?"↓  ":"◷  ")+job.title,17);nameView.setTextColor(0xffeeeeee);r.addView(nameView);TextView priorityText=text("Приоритет: "+QueuePriority.label(job.priority),13);r.addView(priorityText);r.addView(text("Категория: "+categoryLabel(job.categoryId),13));if(!job.subtitle.isEmpty())r.addView(text("Субтитры: "+SubtitleSpec.label(job.subtitle),13));TextView limit=text(limitLabel(job,worker),12);r.addView(limit);TextView state=text(current?worker.detail:queueFormatLabel(job)+" · "+DownloadService.queuedState(this,job,paused),13);state.setPadding(dp(4),dp(4),dp(4),dp(4));state.setTextColor(0xffeeeeee);state.setBackgroundColor(0xff444444);r.addView(state);if(current){TextView metrics=text("",13);r.addView(metrics);SpeedGraph graph=new SpeedGraph(this);r.addView(graph,new LinearLayout.LayoutParams(-1,dp(72)));r.addView(text("До 60 последних измерений скорости",11));android.graphics.drawable.ClipDrawable fill=new android.graphics.drawable.ClipDrawable(new android.graphics.drawable.ColorDrawable(0xff629f20),android.view.Gravity.LEFT,android.graphics.drawable.ClipDrawable.HORIZONTAL);state.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{new android.graphics.drawable.ColorDrawable(0xffaaaaaa),fill}));activeRows.put(job.taskId,new ActiveRow(state,metrics,limit,graph,fill));}else {if(!job.failure.isEmpty()){TextView failure=text(job.failure,13);failure.setTextColor(0xffef5350);r.addView(failure);}DownloadMetrics.Snapshot saved=DownloadService.statsFor(this,job);if(saved.elapsed>0||saved.loaded>0)r.addView(text(metricLine(saved,false),13));}r.setOnClickListener(v->queueMenu(job));line();}if(rows.getChildCount()==0)rows.addView(text(filter.isEmpty()?"Очередь пуста":"Ничего не найдено",16));}
 long now=android.os.SystemClock.elapsedRealtime();if(lastSummaryAt==0||now-lastSummaryAt>=1000){lastSummaryAt=now;updateMetricsSummary(jobs);for(QueueStore.Job job:jobs){ActiveRow r=activeRows.get(job.taskId);DownloadService.Worker w=DownloadService.worker(job.taskId);if(r==null||w==null)continue;DownloadMetrics.Snapshot m=w.stats.snapshot(now);r.state.setText(w.slotReduction()?"Переход в ожидание…":w.cancelled?"Приостановка… "+w.failure:w.detail);r.fill.setLevel(w.unknown?0:Math.max(0,Math.min(100,w.percent))*100);r.state.setTextColor(0xff101010);r.limit.setText(limitLabel(job,w));r.metrics.setText(metricLine(m,true));r.graph.setPoints(m.samples);}}}
 @Override protected void onResume(){super.onResume();if(library!=null&&history&&!settings&&!adding){boolean wasVisible=library.isVisible();library.refresh(HistoryStore.raw(this),search.getText().toString());library.setVisible(activityStarted);if(wasVisible)library.scan(true);}}
 void retryHistory(JSONObject j){
  String source=j.optString("url");if(source.isEmpty()){Toast.makeText(this,"Источник неизвестен",Toast.LENGTH_SHORT).show();return;}
  if(busy){Toast.makeText(this,"Дождитесь завершения поиска",Toast.LENGTH_SHORT).show();return;}
  queueLink(source);retryRecordId=j.optString("recordId");retryFormat=j.optString("format");retrySubtitle=j.optString("subtitle");refreshAddCategory();lookup();
 }
 void shareAvailable(JSONObject j){try{Uri uri=Uri.parse(j.optString("uri"));android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_SEND);intent.setType(j.optString("mimeType","video/mp4"));intent.putExtra(android.content.Intent.EXTRA_STREAM,uri);intent.setClipData(android.content.ClipData.newRawUri("Медиа",uri));intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(android.content.Intent.createChooser(intent,"Поделиться файлом"));}catch(Exception e){Toast.makeText(this,"Не удалось поделиться файлом",Toast.LENGTH_LONG).show();}}
 void reportIssue(){String log=lastError;EditText preview=new EditText(this);preview.setGravity(android.view.Gravity.TOP);preview.setMinLines(5);preview.setMaxLines(12);preview.setText("VidLode " + BuildConfig.VERSION_NAME + "\nAndroid "+android.os.Build.VERSION.RELEASE+"\n\nОписание проблемы:\n\n"+(log.isEmpty()?"":"Журнал:\n"+log.replaceAll("https?://[^\\s<>]+","[URL removed]")));dialog().setTitle("Сообщить об ошибке").setMessage("GitHub Issues — публичный раздел. Проверьте текст и удалите личные данные перед отправкой.").setView(preview).setNegativeButton("Отмена",null).setPositiveButton("Открыть GitHub",(d,w)->{String body=preview.getText().toString();if(body.length()>1500){Toast.makeText(this,"Сократите журнал до 1500 символов",Toast.LENGTH_LONG).show();return;}Uri target=Uri.parse("https://github.com/fr2edom/VideoDownloader/issues/new").buildUpon().appendQueryParameter("title","Ошибка VidLode " + BuildConfig.VERSION_NAME + "").appendQueryParameter("body",body).build();try{startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,target));}catch(Exception e){Toast.makeText(this,"Не удалось открыть GitHub",Toast.LENGTH_LONG).show();}}).show();}
 void showLicenses(){try{String[] names=getAssets().list("licenses");java.util.Arrays.sort(names);dialog().setTitle("Лицензии").setItems(names,(d,w)->{try(java.io.InputStream in=getAssets().open("licenses/"+names[w])){java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);TextView t=text(out.toString("UTF-8"),13);t.setTextIsSelectable(true);t.setPadding(dp(16),dp(12),dp(16),dp(12));ScrollView sc=new ScrollView(this);sc.addView(t);dialog().setTitle(names[w]).setView(sc).setPositiveButton("Закрыть",null).show();}catch(Exception e){Toast.makeText(this,"Не удалось прочитать лицензию",Toast.LENGTH_LONG).show();}}).setNegativeButton("Закрыть",null).show();}catch(Exception e){Toast.makeText(this,"Лицензии недоступны",Toast.LENGTH_LONG).show();}}
 void openAvailable(JSONObject j){try{android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_VIEW);Uri media=Uri.parse(j.optString("uri"));intent.setDataAndType(media,j.optString("mimeType","video/mp4"));if(BundleStorage.canDelete(j)){
  Uri subtitle=Uri.parse(j.optString("subtitleUri"));if("content".equals(subtitle.getScheme())){android.content.ClipData clip=android.content.ClipData.newRawUri("Медиа",media);clip.addItem(new android.content.ClipData.Item(subtitle));intent.setClipData(clip);}
 }intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivity(android.content.Intent.createChooser(intent,"Открыть файл"));}catch(RuntimeException grantError){if(intent.getClipData()==null)throw grantError;intent.setClipData(null);startActivity(android.content.Intent.createChooser(intent,"Открыть файл"));}}catch(Exception e){Toast.makeText(this,"Не удалось открыть файл",Toast.LENGTH_LONG).show();}}
 void queueLink(String initial){showAdd();if(busy){Toast.makeText(this,"Дождитесь завершения поиска",Toast.LENGTH_SHORT).show();return;}url.setText(initial);}
 int rankFormat(JSONObject f){String l=f.optString("label");return l.contains("проверка дорожек")?0:l.contains("объединение")?1:2;}
 Button styled(String label,int icon){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(13);b.setTextColor(new android.content.res.ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xff666666,0xffbdbdbd}));b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3370a821),rounded(0xff303030),rounded(0xffffffff)));b.setMinHeight(dp(52));b.setPadding(dp(12),dp(6),dp(12),dp(6));setIcon(b,icon);return b;}
 void setIcon(Button b,int id){android.graphics.drawable.Drawable d=getDrawable(id).mutate();d.setBounds(0,0,dp(24),dp(24));b.setCompoundDrawables(null,d,null,null);b.setCompoundDrawableTintList(b.getTextColors());}
 TextView header(String value){TextView t=text(value,26);t.setTypeface(null,1);t.setPadding(dp(16),dp(18),dp(16),dp(18));t.setBackgroundColor(0xff272727);return t;}
 void menu(String title,String subtitle,String[] labels,int[] icons,boolean[] enabled,java.util.function.IntConsumer action){
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(20),dp(12),dp(20),dp(12));
  android.app.AlertDialog d=dialog().setView(panel).create();LinearLayout bar=new LinearLayout(this);bar.setGravity(android.view.Gravity.CENTER_VERTICAL);TextView h=text(title,20);h.setTypeface(null,1);bar.addView(h,new LinearLayout.LayoutParams(0,-2,1));Button close=styled("",R.drawable.ui_close);close.setContentDescription("Закрыть");bar.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));close.setOnClickListener(v->d.dismiss());panel.addView(bar);TextView sub=text(subtitle,14);sub.setTextColor(0xffaaaaaa);sub.setPadding(0,0,0,dp(12));panel.addView(sub);
  for(int i=0;i<labels.length;i++){View divider=new View(this);divider.setBackgroundColor(0xff383838);panel.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));final int index=i;Button b=styled(labels[i],icons[i]);b.setGravity(android.view.Gravity.CENTER_VERTICAL);android.graphics.drawable.Drawable icon=getDrawable(icons[i]).mutate();icon.setBounds(0,0,dp(24),dp(24));b.setCompoundDrawables(icon,null,null,null);b.setCompoundDrawablePadding(dp(12));b.setBackgroundColor(android.graphics.Color.TRANSPARENT);b.setTextColor(enabled[i]?(i==labels.length-1?("Отмена".equals(labels[i])?0xffaaaaaa:0xffe17878):0xff80b82d):0xff666666);b.setCompoundDrawableTintList(b.getTextColors());b.setEnabled(enabled[i]);panel.addView(b,new LinearLayout.LayoutParams(-1,dp(56)));b.setOnClickListener(v->{d.dismiss();action.accept(index);});}d.show();}
 void queueMenu(QueueStore.Job job){
  if(QueueStore.index(this,job)<0)return;
  DownloadService.Worker worker=DownloadService.worker(job.taskId);boolean current=worker!=null;boolean held=job.held||QueueStore.paused(this);
  menu("Управление загрузкой",job.title,new String[]{current||!held?"Приостановить загрузку":"Продолжить загрузку","Переместить выше","Переместить ниже","Изменить приоритет","Лимит скорости","Расширенная статистика","Удалить из очереди"},
   new int[]{current?R.drawable.ui_pause:R.drawable.ui_play,R.drawable.ui_up,R.drawable.ui_down,R.drawable.ui_up,R.drawable.ui_document,R.drawable.ui_document,R.drawable.ui_trash},
   new boolean[]{current?worker.canPause():true,QueueStore.canMove(this,job,-1),QueueStore.canMove(this,job,1),!current,true,true,!current||!worker.publishing},w->{
    if(w==0){if(QueueStore.index(this,job)<0)return;boolean activeNow=DownloadService.isRunning(job.taskId);
     if(activeNow!=current){Toast.makeText(this,"Состояние задания изменилось",Toast.LENGTH_SHORT).show();refreshManager();return;}
     if(current){DownloadService.pauseTask(this,job.taskId);}
     else if(held){QueueStore.hold(this,job,false);startQueue();}else{QueueStore.hold(this,job,true);DownloadService.settingsChanged(this);}
    }else if(w<3)QueueStore.move(this,job,w==1?-1:1);else if(w==3)priorityMenu(job);else if(w==4)jobRateDialog(job);else if(w==5)showQueueMetrics(job);else removeJob(job);
    refreshManager();
   });
 }
 void priorityMenu(QueueStore.Job job){menu("Приоритет загрузки",job.title+"\nПри одинаковом приоритете действует порядок очереди.",new String[]{"Высокий","Обычный","Низкий","Отмена"},new int[]{R.drawable.ui_up,R.drawable.ui_play,R.drawable.ui_down,R.drawable.ui_close},new boolean[]{true,true,true,true},w->{if(w==3)return;int p=w==0?QueuePriority.HIGH:w==1?QueuePriority.NORMAL:QueuePriority.LOW;if(!QueueStore.setPriority(this,job,p))Toast.makeText(this,"Задание уже запущено или удалено",Toast.LENGTH_SHORT).show();refreshManager();});}
 TextView folderText;
 String folderLabel(){return "Папка сохранения: "+FolderAccess.label(QueueStore.prefs(this).getString("folder",""));}
 boolean folderPrompted=false,folderPicking=false,folderChecking=false;
 void checkStartupFolder(){if(DownloadService.active||QueueStore.blocked(this))return;String f=QueueStore.prefs(this).getString("folder","");if(!FolderAccess.available(this,f))QueueStore.block(this,f);}
 void checkFolderDialog(){if(!QueueStore.blocked(this)||folderPrompted||folderPicking||folderChecking||isFinishing()||isDestroyed()||DownloadService.active)return;folderPrompted=true;String old=QueueStore.blockedFolder(this);menu("Папка недоступна","Выбранная папка отсутствует или недоступна для записи.\n\n"+FolderAccess.label(old)+"\n\nВыберите новую папку. Настройки и незавершённые задания будут обновлены.",new String[]{"Выбрать новую папку","Повторить проверку","Отмена"},new int[]{R.drawable.ui_folder,R.drawable.ui_search,R.drawable.ui_close},new boolean[]{true,true,true},w->{if(w==0){folderPicking=true;android.content.Intent i=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION|android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);try{startActivityForResult(i,43);}catch(Exception e){folderPicking=false;Toast.makeText(this,"Не удалось открыть выбор папки",Toast.LENGTH_LONG).show();}}else if(w==1)validateFolder(old,true);});}
 void validateFolder(String value,boolean recovery){if(folderChecking)return;folderChecking=true;new Thread(()->{try{FolderAccess.verify(this,value);runOnUiThread(()->{folderChecking=false;try{if(recovery||QueueStore.blocked(this)){String old=QueueStore.blockedFolder(this);QueueStore.recover(this,old,value);}else if(!QueueStore.prefs(this).edit().putString("folder",value).commit())throw new IOException("Не удалось сохранить настройки");folderText.setText(folderLabel());folderPrompted=false;if(!QueueStore.paused(this)&&!DownloadService.active)startQueue();refreshManager();}catch(Exception e){Toast.makeText(this,"Не удалось сохранить папку",Toast.LENGTH_LONG).show();}});}catch(Exception e){runOnUiThread(()->{folderChecking=false;folderPrompted=false;Toast.makeText(this,"Нет доступа к папке",Toast.LENGTH_LONG).show();});}}).start();}
 @Override protected void onActivityResult(int request,int result,android.content.Intent data){super.onActivityResult(request,result,data);if(request==44){if(result==RESULT_OK&&data!=null&&data.getData()!=null){Uri target=data.getData();new Thread(()->{try(OutputStream out=getContentResolver().openOutputStream(target,"wt")){if(out==null)throw new IOException("Нет доступа к файлу");QueueDiagnostics.export(this,out);runOnUiThread(()->Toast.makeText(this,"Журнал сохранён",Toast.LENGTH_SHORT).show());}catch(Exception e){runOnUiThread(()->Toast.makeText(this,"Не удалось сохранить журнал",Toast.LENGTH_LONG).show());}}).start();}return;}if(request!=42&&request!=43)return;folderPicking=false;if(result!=RESULT_OK||data==null||data.getData()==null)return;try{Uri u=data.getData();int flags=data.getFlags()&(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);if((flags&android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==0)throw new IOException("Нет разрешения на запись");getContentResolver().takePersistableUriPermission(u,flags);validateFolder(u.toString(),request==43);}catch(Exception e){Toast.makeText(this,"Нет доступа к папке",Toast.LENGTH_LONG).show();}}
 boolean shortcut(android.content.Intent intent){if(intent==null)return false;String a=intent.getAction();if(QueueWidget.OPEN.equals(a)){showQueue();}else if(QueueWidget.OPEN_LIBRARY.equals(a)){selectManager(true);}else if(QueueWidget.OPEN_ADD.equals(a)){showAdd();}else if(QueueWidget.OPEN_PASTE.equals(a)){showAdd();widgetPastePending=true;url.post(()->pasteFromWidget());}else if("ru.home.vidlode.ADD".equals(a)){showAdd();url.post(()->{if(!busy)paste.performClick();});}else if("ru.home.vidlode.STOP".equals(a)){DownloadService.requestPause(this);finish();}else if("ru.home.vidlode.RESUME".equals(a)){QueueStore.resumeAll(this);startQueue();if(!QueueStore.blocked(this))finish();}else return false;intent.setAction(null);return true;}
 void removeJob(QueueStore.Job job){
  if(QueueStore.index(this,job)<0)return;DownloadService.Worker w=DownloadService.worker(job.taskId);
  if(w!=null){
   if(w.publishing){Toast.makeText(this,"Дождитесь сохранения видео",Toast.LENGTH_SHORT).show();return;}
   if(!w.cancelled)DownloadService.pauseTask(this,job.taskId);else QueueStore.hold(this,job,true);
   Toast.makeText(this,"Остановка выбранной загрузки…",Toast.LENGTH_SHORT).show();
   handler.postDelayed(new Runnable(){public void run(){if(isDestroyed()||isFinishing())return;if(DownloadService.isRunning(job.taskId)){handler.postDelayed(this,300);return;}removeJob(job);}},300);return;
  }
  try{QueueStore.removeWithPartial(this,job);DownloadService.settingsChanged(this);refreshManager();}catch(Exception e){lastError=android.util.Log.getStackTraceString(e);Toast.makeText(this,"Не удалось удалить временные файлы",Toast.LENGTH_LONG).show();}
 }
 android.app.AlertDialog.Builder dialog(){return new SafeDialogBuilder(this,R.style.AppDialog);}
 void deleteTree(File f){File[] children=f.listFiles();if(children!=null)for(File c:children)deleteTree(c);f.delete();}
 void error(Exception e){runOnUiThread(()->{setBusy(false);lastError=android.util.Log.getStackTraceString(e);progress.setProgress(0);details.setText("");String m=e.getMessage();String low=lastError.toLowerCase(java.util.Locale.ROOT);String friendly=low.contains("only available to followers")?"Видео доступно только подписчикам":low.contains("incompleteread")?"Сервер передал неполный ответ. Повторите поиск позже.":low.contains("unsupported url")?(low.contains("ok.ru/clip/")?"Не удалось обработать ссылку OK Клипа":"Ссылка пока не поддерживается"):(low.contains("no address associated")||low.contains("name resolution"))?"Ошибка DNS. Повторите скачивание той же ссылки и качества.":low.contains("timed out")?"Превышено время ожидания ответа":low.contains("загрузка отменена")?"Загрузка отменена":(m==null?e.toString():m.substring(Math.max(0,m.length()-350)));status.setText(friendly+"\nСообщить об ошибке можно в настройках.");});}
}




