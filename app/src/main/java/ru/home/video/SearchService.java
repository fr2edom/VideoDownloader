package ru.home.video;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import com.chaquo.python.Python;

/** Private, separate process. No queue or media writes. One inspection at a time. */
public final class SearchService extends Service {
 static final int START=1, STOP=2, ATTEMPT=3, OK=4, ERROR=5, STARTED=6, RUNTIME_CHECK=7;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final Messenger endpoint=new Messenger(new Handler(Looper.getMainLooper(),this::receive));
 private int active=0;
 private Callback callback;

 public static final class Callback {
  private final Messenger reply;private final int id;private final String jsRuntime;
  private volatile boolean cancelled;
  private volatile String reason="unknown";
  Callback(Messenger reply,int id,String jsRuntime){this.reply=reply;this.id=id;this.jsRuntime=jsRuntime;}
  public String javascriptRuntime(){return jsRuntime;}
  public boolean cancelled(){return cancelled;}
  public void retry(){}
  public void attempt(int n){send(reply,ATTEMPT,id,Integer.toString(n),null);}
  public void searchFailure(String value){reason=SearchDiagnostics.kind(value);}
 }
 private static void send(Messenger reply,int what,int id,String value,String reason){
  if(reply==null)return;
  Message msg=Message.obtain(null,what,id,0);Bundle b=new Bundle();
  if(value!=null)b.putString("value",value);
  if(reason!=null)b.putString("reason",reason);
  msg.setData(b);try{reply.send(msg);}catch(RemoteException|RuntimeException ignored){}
 }
 @Override public IBinder onBind(Intent intent){return endpoint.getBinder();}
 private boolean receive(Message msg){
  int id=msg.arg1;
  if(msg.what==STOP){
   if(active==id&&callback!=null){
    callback.cancelled=true;
    // The main app and its DownloadService are in another process.
    android.os.Process.killProcess(android.os.Process.myPid());
   }
   return true;
  }
  if(msg.what!=START||msg.replyTo==null)return false;
  Messenger reply=msg.replyTo;
  if(active!=0){send(reply,ERROR,id,null,"worker_exit");return true;}
  String url=msg.getData().getString("url","");
  boolean diagnose=msg.getData().getBoolean("diagnose",false);
  final String session=msg.getData().getString("session");
  msg.getData().remove("session");
  if(session!=null&&(diagnose||session.isEmpty()||session.length()>65536||SearchDiagnostics.youtubeVideoUrl(url).isEmpty())){
   send(reply,ERROR,id,null,"session_invalid");return true;
  }
  String rejected=diagnose?"":SearchDiagnostics.preflight(url);
  if(!rejected.isEmpty()){send(reply,ERROR,id,null,rejected);return true;}
  final int probe=msg.getData().getInt("probe",6);
  active=id;Callback cb=new Callback(reply,id,new java.io.File(getApplicationInfo().nativeLibraryDir,"libvidlode_qjs.so").getAbsolutePath());callback=cb;
  send(reply,STARTED,id,Integer.toString(android.os.Process.myPid()),null);
  new Thread(()->{
   String data=null,reason="unknown";
   try{
    if(diagnose||"youtube".equals(SearchDiagnostics.sourceUrl(url))){
     if(!diagnose)cb.attempt(0);
     String check=SearchDiagnostics.runtimeCheck(Python.getInstance().getModule("youtube_policy")
       .callAttr("runtime_selftest",cb.javascriptRuntime()).toString());
     send(reply,RUNTIME_CHECK,id,check,null);
     if(diagnose)data=new org.json.JSONObject().put("runtime",check).toString();
    }
    if(!diagnose&&!cb.cancelled){
     if(session!=null)data=Python.getInstance().getModule("downloader").callAttr("inspect_session",url,cb,session).toString();
     else data=Python.getInstance().getModule("downloader").callAttr("inspect",url,cb,probe).toString();
    }
    if(data!=null&&data.length()>200000){data=null;reason="extractor_error";}
   }catch(Exception e){reason=cb.reason;}
   final String result=data,why=reason;
   main.post(()->{if(active!=id)return;active=0;callback=null;
    if(!cb.cancelled)send(reply,result!=null?OK:ERROR,id,result,why);
   });
  },"vidlode-inspect").start();
  return true;
 }
 @Override public void onDestroy(){
  if(callback!=null){callback.cancelled=true;android.os.Process.killProcess(android.os.Process.myPid());}
  super.onDestroy();
 }
}

