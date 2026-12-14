package ru.home.video;
import android.app.Activity;
import android.os.Bundle;
import android.content.ContentValues;
import android.provider.MediaStore;
import android.net.Uri;
import android.widget.*;
import android.view.View;
import com.chaquo.python.Python;
import org.json.*;
import java.io.*;
import java.nio.file.Files;
import java.util.ArrayList;

public class MainActivity extends Activity {
 EditText url; TextView status; Spinner quality; Button inspect,download; ProgressBar progress;
 ArrayList<String> ids=new ArrayList<>(); String inspected=""; boolean busy=false; String lastError=""; TextView details;
 volatile boolean cancelRequested=false; Button cancel,open,paste; String videoTitle="Видео"; Uri savedUri;
 public class Callback { public boolean cancelled(){return false;} public void attempt(int n){runOnUiThread(()->status.setText("Получение информации: попытка "+n+" из 6"));} }
 @Override public void onCreate(Bundle b){super.onCreate(b); if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
 LinearLayout l=new LinearLayout(this);l.setOrientation(1);int p=(int)(20*getResources().getDisplayMetrics().density);l.setPadding(p,p,p,p);
 ScrollView scroll=new ScrollView(this);scroll.addView(l);setContentView(scroll); scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets i=insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());v.setPadding(i.left,i.top,i.right,i.bottom);return insets;});scroll.requestApplyInsets();
 TextView title=new TextView(this);title.setText("Video Downloader 0.14.1");title.setTextSize(26);l.addView(title);
 TextView sites=new TextView(this);sites.setText("VK Видео • RUTUBE • OK.RU");l.addView(sites);
 url=new EditText(this);url.setHint("HTTPS-ссылка на видео");url.setInputType(17);l.addView(url); paste=new Button(this);paste.setText("Вставить ссылку");l.addView(paste);paste.setOnClickListener(v->{if(busy)return;android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(c.hasPrimaryClip())url.setText(c.getPrimaryClip().getItemAt(0).coerceToText(this));});
 inspect=new Button(this);inspect.setText("Найти видео");l.addView(inspect);
 status=new TextView(this);l.addView(status);TextView q=new TextView(this);q.setText("Качество видео");l.addView(q);quality=new Spinner(this);l.addView(quality);
 download=new Button(this);download.setText("Скачать видео");download.setEnabled(false);l.addView(download);
 cancel=new Button(this);cancel.setText("Приостановить очередь");cancel.setEnabled(false);l.addView(cancel);cancel.setOnClickListener(v->{if(!DownloadService.publishing){QueueStore.pause(this);DownloadService.cancelled=true;}cancel.setEnabled(false);status.setText("Отмена…");});
 progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);l.addView(progress);details=new TextView(this);l.addView(details);Button log=new Button(this);log.setText("Копировать журнал ошибки");l.addView(log);log.setOnClickListener(v->{android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(android.content.ClipData.newPlainText("VideoDownloader",lastError));Toast.makeText(this,lastError.isEmpty()?"Ошибок нет":"Журнал скопирован",Toast.LENGTH_SHORT).show();});
 TextView folder=new TextView(this);folder.setText("Сохранение: Download/VideoDownloader");l.addView(folder);
 open=new Button(this);open.setText("Открыть скачанное видео");open.setEnabled(false);l.addView(open);open.setOnClickListener(v->{if(savedUri==null)return;android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_VIEW);intent.setDataAndType(savedUri,"video/mp4");intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivity(android.content.Intent.createChooser(intent,"Открыть видео"));}catch(android.content.ActivityNotFoundException e){Toast.makeText(this,"Видеоплеер не найден",Toast.LENGTH_SHORT).show();}});
 clear=new Button(this);clear.setText("Удалить незавершённые загрузки");l.addView(clear);clear.setOnClickListener(v->{if(busy||DownloadService.active)return;new android.app.AlertDialog.Builder(this).setMessage("Удалить все сохранённые части загрузок?").setNegativeButton("Нет",null).setPositiveButton("Удалить",(d,w)->{if(!busy&&!DownloadService.active){deleteTree(new File(getFilesDir(),"partial"));Toast.makeText(this,"Очистка завершена",Toast.LENGTH_SHORT).show();}}).show();});
 Button queue=new Button(this);queue.setText("Очередь загрузок");l.addView(queue);queue.setOnClickListener(v->showQueue());Button add=new Button(this);add.setText("Добавить видео в очередь");l.addView(add);add.setOnClickListener(v->queueLink(""));TextView ver=new TextView(this);l.addView(ver);new Thread(()->{try{String t=Python.getInstance().getModule("downloader").callAttr("versions").toString();runOnUiThread(()->ver.setText(t));}catch(Exception e){runOnUiThread(()->ver.setText("Версия Python недоступна"));}}).start();
 url.addTextChangedListener(new android.text.TextWatcher(){
 public void beforeTextChanged(CharSequence s,int start,int count,int after){}
 public void onTextChanged(CharSequence s,int start,int before,int count){if(!busy){ids.clear();inspected="";quality.setAdapter(null);download.setEnabled(false);progress.setProgress(0);details.setText("");status.setText("");lastError="";}}
 public void afterTextChanged(android.text.Editable e){}
 });
 inspect.setOnClickListener(v->lookup());download.setOnClickListener(v->save()); sync(); receiveShare(getIntent()); }
 @Override protected void onNewIntent(android.content.Intent intent){super.onNewIntent(intent);setIntent(intent);sync();receiveShare(intent);}
 void receiveShare(android.content.Intent intent){
  if(intent==null||!android.content.Intent.ACTION_SEND.equals(intent.getAction()))return;
  CharSequence text=intent.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT);
  intent.setAction(null);intent.removeExtra(android.content.Intent.EXTRA_TEXT);
  
  if(text!=null){java.util.regex.Matcher m=android.util.Patterns.WEB_URL.matcher(text);while(m.find()){
   String candidate=m.group().replaceAll("[.,;!?)]+$", "");
   Uri parsed=Uri.parse(candidate);String host=parsed.getHost();
   if(!"https".equalsIgnoreCase(parsed.getScheme())||host==null)continue;
   host=host.toLowerCase(java.util.Locale.ROOT);
   for(String domain:new String[]{"vk.ru","vk.com","vkvideo.ru","ok.ru","rutube.ru"}){
    if(host.equals(domain)||host.endsWith("."+domain)){if(busy||DownloadService.active)queueLink(candidate);else{url.setText(candidate);lookup();}return;}
   }
  }}
  Toast.makeText(this,"Поддерживаемая HTTPS-ссылка не найдена",Toast.LENGTH_LONG).show();
 }
 void setBusy(boolean b){busy=b;paste.setEnabled(!b);if(!b)cancel.setEnabled(false);inspect.setEnabled(!b);url.setEnabled(!b);quality.setEnabled(!b);download.setEnabled(!b&&!ids.isEmpty());progress.setIndeterminate(b);}
 void lookup(){if(DownloadService.active)return;String u=url.getText().toString().trim();ids.clear();inspected="";quality.setAdapter(null);progress.setProgress(0);details.setText("");lastError="";setBusy(true);status.setText("Получение форматов…");new Thread(()->{try{
 JSONObject obj=new JSONObject(Python.getInstance().getModule("downloader").callAttr("inspect",u,new Callback()).toString());JSONArray a=obj.getJSONArray("formats");ArrayList<String> labels=new ArrayList<>(), keys=new ArrayList<>();for(int i=0;i<a.length();i++){JSONObject f=a.getJSONObject(i);keys.add(f.getString("id"));labels.add(f.getString("label"));}
 runOnUiThread(()->{ids.addAll(keys);inspected=u;quality.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));videoTitle=obj.optString("title","Видео");int seconds=obj.optInt("duration",0);status.setText(obj.optString("title")+(seconds>0?"\nПродолжительность: "+(seconds/60)+" мин "+(seconds%60)+" с":""));setBusy(false);});
 }catch(Exception e){error(e);}}).start();}
 Button clear; long seen=-1; boolean attached=false; final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
 final Runnable tick=new Runnable(){public void run(){sync();handler.postDelayed(this,300);}};
 @Override protected void onStart(){super.onStart();handler.removeCallbacks(tick);handler.post(tick);}
 @Override protected void onStop(){handler.removeCallbacks(tick);super.onStop();}
 void sync(){if(DownloadService.active){if(!attached||seen!=DownloadService.generation){setBusy(true);url.setText(DownloadService.link);ids.clear();ids.add(DownloadService.format);inspected=DownloadService.link;videoTitle=DownloadService.title;quality.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{DownloadService.label}));seen=DownloadService.generation;attached=true;}clear.setEnabled(false);cancel.setEnabled(!DownloadService.cancelled&&!DownloadService.publishing);status.setText(DownloadService.cancelled?"Отмена…":DownloadService.title+"\n"+DownloadService.message);progress.setIndeterminate(DownloadService.unknown);progress.setProgress(DownloadService.percent);details.setText(DownloadService.detail);}else if(attached|| (seen!=DownloadService.generation && DownloadService.generation>0)){seen=DownloadService.generation;attached=false;setBusy(true);url.setText(DownloadService.link);ids.clear();inspected="";quality.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{DownloadService.label}));setBusy(false);clear.setEnabled(true);status.setText(DownloadService.message);details.setText(DownloadService.detail);progress.setProgress(DownloadService.percent);lastError=DownloadService.errorLog;savedUri=DownloadService.resultUri;open.setEnabled(savedUri!=null);}}
 void save(){if(DownloadService.active)return;String u=url.getText().toString().trim();if(!u.equals(inspected)){status.setText("Сначала найдите видео по новой ссылке");return;}int i=quality.getSelectedItemPosition();if(i<0||i>=ids.size())return;QueueStore.add(this,new QueueStore.Job(u,ids.get(i),quality.getSelectedItem().toString(),videoTitle));startQueue();}
 void startQueue(){if(DownloadService.active)return;QueueStore.resume(this);QueueStore.Job j=QueueStore.next(this);if(j==null)return;DownloadService.prepare(j);try{startForegroundService(new android.content.Intent(this,DownloadService.class).setAction("start"));sync();}catch(Exception e){DownloadService.active=false;QueueStore.pause(this);seen=DownloadService.generation;error(e);}}
 void showQueue(){
  LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);int pad=(int)(16*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);
  TextView summary=new TextView(this);panel.addView(summary);ScrollView sc=new ScrollView(this);LinearLayout rows=new LinearLayout(this);rows.setOrientation(1);sc.addView(rows);panel.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
  Button toggle=new Button(this);panel.addView(toggle);Button add=new Button(this);add.setText("Добавить видео");panel.addView(add);Button close=new Button(this);close.setText("Закрыть");panel.addView(close);
  android.app.Dialog dialog=new android.app.Dialog(this);dialog.setContentView(panel);dialog.setTitle("Менеджер загрузок");
  final String[] signature={null};final TextView[] activeText={null};final ProgressBar[] activeBar={null};
  Runnable refresh=new Runnable(){public void run(){if(!dialog.isShowing())return;ArrayList<QueueStore.Job> jobs=QueueStore.jobs(MainActivity.this);boolean running=DownloadService.active;boolean paused=QueueStore.paused(MainActivity.this);summary.setText("Очередь: "+jobs.size()+" · "+(running?(DownloadService.cancelled?"Приостановка…":"Скачивание"):paused?"Приостановлена":"Ожидание"));toggle.setText(running?"Приостановить очередь":"Продолжить / повторить");toggle.setEnabled(running?!DownloadService.cancelled&&!DownloadService.publishing:!jobs.isEmpty());
   String sig=QueueStore.prefs(MainActivity.this).getString("jobs","[]")+running+paused+DownloadService.generation;
   if(!sig.equals(signature[0])){signature[0]=sig;rows.removeAllViews();activeText[0]=null;activeBar[0]=null;
    for(int i=0;i<jobs.size();i++){QueueStore.Job job=jobs.get(i);boolean current=i==0&&running;TextView name=new TextView(MainActivity.this);name.setText((i+1)+". "+job.title+"\n"+job.label);name.setTextSize(17);rows.addView(name);TextView state=new TextView(MainActivity.this);rows.addView(state);if(current){activeText[0]=state;ProgressBar bar=new ProgressBar(MainActivity.this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);rows.addView(bar);activeBar[0]=bar;}else{state.setText(i==0&&paused?"Приостановлено / повторить":"Ожидает");LinearLayout actions=new LinearLayout(MainActivity.this);rows.addView(actions);Button up=new Button(MainActivity.this);up.setText("↑");actions.addView(up);up.setEnabled(i>(running?1:0));up.setOnClickListener(v->QueueStore.move(MainActivity.this,job,-1));Button down=new Button(MainActivity.this);down.setText("↓");actions.addView(down);down.setEnabled(i<jobs.size()-1);down.setOnClickListener(v->QueueStore.move(MainActivity.this,job,1));Button remove=new Button(MainActivity.this);remove.setText("Удалить");actions.addView(remove);remove.setOnClickListener(v->new android.app.AlertDialog.Builder(MainActivity.this).setMessage("Удалить из очереди: "+job.title+"?").setNegativeButton("Нет",null).setPositiveButton("Удалить",(d,w)->QueueStore.remove(MainActivity.this,QueueStore.index(MainActivity.this,job))).show());}View space=new View(MainActivity.this);rows.addView(space,new LinearLayout.LayoutParams(-1,pad));}
   }if(activeText[0]!=null){activeText[0].setText(DownloadService.message+"\n"+DownloadService.detail);activeBar[0].setIndeterminate(DownloadService.unknown);activeBar[0].setProgress(DownloadService.percent);}handler.postDelayed(this,500);
  }};
  toggle.setOnClickListener(v->{if(DownloadService.active){if(!DownloadService.publishing){QueueStore.pause(this);DownloadService.cancelled=true;}}else startQueue();});add.setOnClickListener(v->{dialog.dismiss();queueLink("");});close.setOnClickListener(v->dialog.dismiss());dialog.setOnDismissListener(d->handler.removeCallbacks(refresh));dialog.show();dialog.getWindow().setLayout(-1,-1);handler.post(refresh);
 }
 void queueLink(String initial){EditText input=new EditText(this);input.setInputType(17);input.setText(initial);new android.app.AlertDialog.Builder(this).setTitle("Ссылка для очереди").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Найти",(d,w)->{String u=input.getText().toString().trim();Toast.makeText(this,"Поиск форматов для очереди",Toast.LENGTH_SHORT).show();new Thread(()->{try{JSONObject obj=new JSONObject(Python.getInstance().getModule("downloader").callAttr("inspect",u,new QueueCallback()).toString());JSONArray a=obj.getJSONArray("formats");String[] labels=new String[a.length()], keys=new String[a.length()];for(int i=0;i<a.length();i++){labels[i]=a.getJSONObject(i).getString("label");keys[i]=a.getJSONObject(i).getString("id");}runOnUiThread(()->{if(isFinishing()||isDestroyed())return;new android.app.AlertDialog.Builder(this).setTitle(obj.optString("title","Видео")).setItems(labels,(x,i)->{QueueStore.add(this,new QueueStore.Job(u,keys[i],labels[i],obj.optString("title","Видео")));Toast.makeText(this,"Добавлено в очередь",Toast.LENGTH_SHORT).show();if(!DownloadService.active)startQueue();}).setNegativeButton("Отмена",null).show();});}catch(Exception e){runOnUiThread(()->{lastError=android.util.Log.getStackTraceString(e);Toast.makeText(this,"Не удалось найти форматы. См. журнал.",Toast.LENGTH_LONG).show();});}}).start();}).show();}
 public class QueueCallback {public boolean cancelled(){return false;}public void attempt(int n){}}

 void deleteTree(File f){File[] children=f.listFiles();if(children!=null)for(File c:children)deleteTree(c);f.delete();}
 void error(Exception e){runOnUiThread(()->{setBusy(false);lastError=android.util.Log.getStackTraceString(e);progress.setProgress(0);details.setText("");String m=e.getMessage();String low=lastError.toLowerCase(java.util.Locale.ROOT);String friendly=low.contains("only available to followers")?"Видео доступно только подписчикам":low.contains("incompleteread")?"Сервер передал неполный ответ. Повторите поиск позже.":low.contains("unsupported url")?(low.contains("ok.ru/clip/")?"Не удалось обработать ссылку OK Клипа":"Ссылка пока не поддерживается"):(low.contains("no address associated")||low.contains("name resolution"))?"Ошибка DNS. Повторите скачивание той же ссылки и качества.":low.contains("timed out")?"Превышено время ожидания ответа":low.contains("загрузка отменена")?"Загрузка отменена":(m==null?e.toString():m.substring(Math.max(0,m.length()-350)));status.setText(friendly+"\nПолный журнал можно скопировать.");});}
}
