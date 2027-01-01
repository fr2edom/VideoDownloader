package ru.home.video;

import android.content.*;
import android.os.*;
import org.json.JSONObject;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** Deadline-enforced metadata IPC; never blocks the activity or runs yt-dlp in the queue process. */
final class SearchClient {
 private static final Handler MAIN=new Handler(Looper.getMainLooper());
 private static final Semaphore SERIAL=new Semaphore(1);
 private static final AtomicInteger NEXT=new AtomicInteger(1);
 static final class Failure extends IOException {
  final String reason;
  Failure(String reason){super(SearchDiagnostics.kind(reason));this.reason=SearchDiagnostics.kind(reason);}
 }
 private static volatile String lastYouTubeAccess="Доступ: ещё не проверялся в этом запуске";
 static String lastYouTubeAccess(){return lastYouTubeAccess;}
 private SearchClient(){}
 static JSONObject inspect(Context context,String url,int probe,long deadline,BooleanSupplier cancelled,IntConsumer attempt) throws Exception {
  return request(context,url,probe,deadline,cancelled,attempt,false,null);
 }
 static JSONObject diagnose(Context context,long deadline,BooleanSupplier cancelled) throws Exception {
  return request(context,"",0,deadline,cancelled,n->{},true,null);
 }
 static JSONObject inspectSession(Context context,String url,String cookies,long deadline,BooleanSupplier cancelled,IntConsumer attempt) throws Exception {
  if(cookies==null||cookies.isEmpty()||cookies.length()>65536)throw new Failure("session_invalid");
  if(SearchDiagnostics.youtubeVideoUrl(url).isEmpty())throw new Failure("session_scope");
  return request(context,url,0,deadline,cancelled,attempt,false,cookies);
 }
 private static JSONObject request(Context context,String url,int probe,long deadline,BooleanSupplier cancelled,IntConsumer attempt,boolean diagnose,String cookies) throws Exception {
  String rejected=diagnose?"":SearchDiagnostics.preflight(url);
  if(!rejected.isEmpty())throw new Failure(rejected);
  while(true){
   if(cancelled.getAsBoolean())throw new Failure("cancelled");
   long left=SearchGate.workRemaining(deadline,SystemClock.elapsedRealtime());
   if(left<=0)throw new Failure("timeout");
   if(SERIAL.tryAcquire(Math.min(100,left),TimeUnit.MILLISECONDS))break;
  }
  Request request=new Request(context.getApplicationContext(),url,probe,cancelled,attempt,diagnose,cookies);
  String outcome="unknown";
  long started=SystemClock.elapsedRealtime();
  try{
   MAIN.post(request::bind);
   while(true){
    if(cancelled.getAsBoolean())throw new Failure("cancelled");
    long left=SearchGate.workRemaining(deadline,SystemClock.elapsedRealtime());
    if(left<=0)throw new Failure("timeout");
    if(request.done.await(Math.min(100,left),TimeUnit.MILLISECONDS)){
     if(cancelled.getAsBoolean())throw new Failure("cancelled");
     if(request.result!=null){JSONObject obj=new JSONObject(request.result);outcome="metadata_found";return obj;}
     throw new Failure(request.reason);
    }
   }
  }catch(Failure e){outcome=e.reason;throw e;}
  finally{
   request.closed=true;MAIN.post(request::close);
   try{request.cleaned.await(Math.min(SearchGate.CLEANUP_MS,SearchGate.remaining(deadline,SystemClock.elapsedRealtime())),TimeUnit.MILLISECONDS);}
   finally{
    try{
     if(!diagnose&&"youtube".equals(SearchDiagnostics.sourceUrl(url))){
      long elapsed=Math.max(0,SystemClock.elapsedRealtime()-started);
      QueueDiagnostics.log(context,"youtube access result="+outcome+" runtime="+request.runtime+" attempts="+request.attempts+" elapsedMs="+elapsed+" method="+(request.sessionTest?"cookies_test":"anonymous"));
      if(!"cancelled".equals(outcome)&&!cancelled.getAsBoolean()){
       String access="metadata_found".equals(outcome)?"Метаданные получены. Загрузка ещё не проверена.":SearchDiagnostics.messageFor(outcome,url);
       lastYouTubeAccess="Доступ — последняя проверка "+(request.sessionTest?"с cookies":"без авторизации")+" ("+(elapsed/1000.0)+" с, попыток: "+request.attempts+"):\n"+access+"\n\nДвижок при поиске:\n"+SearchDiagnostics.runtimeMessage(request.runtime);
      }
     }
    }finally{SERIAL.release();}
   }
  }
 }
 private static final class Request implements ServiceConnection {
  final Context context;final String url;final int probe,id=NEXT.getAndIncrement();
  final BooleanSupplier cancelled;final IntConsumer attempt;final boolean diagnose,sessionTest;volatile String cookies;
  final CountDownLatch done=new CountDownLatch(1),cleaned=new CountDownLatch(1);
  volatile boolean closed;boolean bound,finished;Messenger remote;
  volatile String result,reason="worker_exit",runtime="unknown";volatile int attempts;int servicePid;
  final Messenger reply=new Messenger(new Handler(Looper.getMainLooper(),this::receive));
  Request(Context c,String u,int p,BooleanSupplier stop,IntConsumer a,boolean diagnostic,String session){context=c;url=u;probe=p;cancelled=stop;attempt=a;diagnose=diagnostic;sessionTest=session!=null;cookies=session;}
  void bind(){
   if(closed||cancelled.getAsBoolean()){complete(null,"cancelled");return;}
   try{bound=context.bindService(new Intent(context,SearchService.class),this,Context.BIND_AUTO_CREATE);
    if(!bound)complete(null,"worker_exit");
   }catch(RuntimeException e){complete(null,"worker_exit");}
  }
  @Override public void onServiceConnected(ComponentName name,IBinder binder){
   if(closed||finished||cancelled.getAsBoolean()){complete(null,"cancelled");return;}
   remote=new Messenger(binder);
   Message msg=Message.obtain(null,SearchService.START,id,0);msg.replyTo=reply;
   Bundle b=new Bundle();b.putString("url",url);b.putInt("probe",probe);b.putBoolean("diagnose",diagnose);if(sessionTest)b.putString("session",cookies);cookies=null;msg.setData(b);
   try{remote.send(msg);}catch(RemoteException|RuntimeException e){complete(null,"worker_exit");}
  }
  @Override public void onServiceDisconnected(ComponentName name){complete(null,"worker_exit");}
  @Override public void onBindingDied(ComponentName name){complete(null,"worker_exit");}
  @Override public void onNullBinding(ComponentName name){complete(null,"worker_exit");}
  boolean receive(Message msg){
   if(msg.arg1!=id||finished)return true;
   String value=msg.getData().getString("value");
   if(msg.what==SearchService.STARTED){
    try{servicePid=Integer.parseInt(value);}catch(Exception ignored){}
    return true;
   }
   if(closed||cancelled.getAsBoolean())return true;
   if(msg.what==SearchService.ATTEMPT){try{int n=Integer.parseInt(value);attempts=n;attempt.accept(n);}catch(RuntimeException ignored){}}
   else if(msg.what==SearchService.RUNTIME_CHECK){runtime=SearchDiagnostics.runtimeCheck(value);QueueDiagnostics.log(context,"youtube runtime check="+runtime+" standalone="+diagnose);}
   else if(msg.what==SearchService.OK)complete(value,"extractor_error");
   else if(msg.what==SearchService.ERROR)complete(null,msg.getData().getString("reason","unknown"));
   return true;
  }
  void complete(String value,String why){
   if(finished)return;finished=true;result=value;reason=SearchDiagnostics.kind(why);done.countDown();
  }
  void close(){
   cookies=null;
   try{
    if(!finished&&remote!=null){
     // Stop only this request in the private search process. If its main looper
     // is hung, a PID supplied by that live private binder is a fallback.
     try{remote.send(Message.obtain(null,SearchService.STOP,id,0));}catch(RemoteException|RuntimeException ignored){}
     if(servicePid>0&&servicePid!=android.os.Process.myPid()&&remote.getBinder().isBinderAlive()){
      try{android.os.Process.killProcess(servicePid);}catch(RuntimeException ignored){}
     }
    }
   }finally{
    try{if(bound){bound=false;context.unbindService(this);}}catch(RuntimeException ignored){}
    cleaned.countDown();
   }
  }
 }
}
