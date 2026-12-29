package ru.home.video;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;

/** App-owned cache only. Search process and download staging never write here. */
final class CacheManager {
 private static CacheManager instance;
 private final SharedPreferences prefs;
 final ManagedCache disk;
 final ExecutorService settingsWorker=Executors.newSingleThreadExecutor(r->new Thread(()->{
  android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);r.run();
 },"VidLode-cache"));
 private static final int MAX_NETWORK=3*1024*1024;
 static synchronized CacheManager get(Context context){
  if(instance==null)instance=new CacheManager(context.getApplicationContext());
  return instance;
 }
 private CacheManager(Context c){
  prefs=c.getSharedPreferences("managed_cache",Context.MODE_PRIVATE);
  File parent=c.getCacheDir();
  if(parent==null)parent=new File(c.getApplicationInfo().dataDir,"cache");
  disk=new ManagedCache(new File(parent,"vidlode-images-v1"),limit());
  settingsWorker.execute(()->{try{disk.maintain();}catch(IOException|RuntimeException ignored){}});
 }
 int limit(){return ManagedCache.validLimit(prefs.getInt("limitMiB",ManagedCache.DEFAULT_MIB));}
 ManagedCache.Result setLimit(int mib)throws IOException{
  if(!prefs.edit().putInt("limitMiB",ManagedCache.validLimit(mib)).commit())throw new IOException("Не удалось сохранить лимит");
  return disk.setLimit(mib);
 }
 long generation(){return disk.generation();}
 Bitmap load(int kind,String key,long token){
  try{
   byte[] data=disk.read(kind,key,token);
   if(data==null)return null;
   Bitmap bitmap=decode(data,512);
   return bitmap;
  }catch(IOException|RuntimeException|OutOfMemoryError ignored){return null;}
 }
 void save(int kind,String key,Bitmap image,long token){
  if(image==null||generation()!=token)return;
  try(ByteArrayOutputStream data=new ByteArrayOutputStream()){
   if(image.compress(Bitmap.CompressFormat.JPEG,82,data))disk.write(kind,key,data.toByteArray(),token);
  }catch(IOException|RuntimeException|OutOfMemoryError ignored){}
 }
 private static Bitmap decode(byte[] data,int max){
  BitmapFactory.Options b=new BitmapFactory.Options();b.inJustDecodeBounds=true;
  BitmapFactory.decodeByteArray(data,0,data.length,b);
  if(b.outWidth<=0||b.outHeight<=0)return null;
  int largest=Math.max(b.outWidth,b.outHeight),sample=1;
  while(largest/sample>max*2&&sample<1<<29)sample*=2;
  b.inJustDecodeBounds=false;b.inSampleSize=sample;b.inPreferredConfig=Bitmap.Config.ARGB_8888;
  Bitmap original=BitmapFactory.decodeByteArray(data,0,data.length,b);
  if(original==null)return null;
  int w=original.getWidth(),h=original.getHeight(),big=Math.max(w,h);
  if(big<=max)return original;
  Bitmap smaller=Bitmap.createScaledBitmap(original,Math.max(1,(int)((long)w*max/big)),Math.max(1,(int)((long)h*max/big)),true);
  if(smaller!=original)original.recycle();
  return smaller;
 }
 Bitmap searchPreview(String url,long token){
  Bitmap cached=load(ManagedCache.SEARCH,url,token);if(cached!=null)return cached;
  if(token!=generation())return null;
  HttpURLConnection conn=null;
  try{
   URL target=new URL(url);if(!"https".equals(target.getProtocol()))return null;
   conn=(HttpURLConnection)target.openConnection();conn.setConnectTimeout(5000);conn.setReadTimeout(5000);
   if(conn.getContentLengthLong()>MAX_NETWORK)return null;
   try(InputStream in=conn.getInputStream();ByteArrayOutputStream data=new ByteArrayOutputStream()){
    byte[] buffer=new byte[8192];int n;long end=android.os.SystemClock.elapsedRealtime()+10000;
    while((n=in.read(buffer))!=-1){if(data.size()+n>MAX_NETWORK||generation()!=token||android.os.SystemClock.elapsedRealtime()>end)return null;data.write(buffer,0,n);}
    Bitmap image=decode(data.toByteArray(),512);save(ManagedCache.SEARCH,url,image,token);return image;
   }
  }catch(IOException|RuntimeException|OutOfMemoryError e){return null;}finally{if(conn!=null)conn.disconnect();}
 }
}
