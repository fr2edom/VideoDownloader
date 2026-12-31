package ru.home.video;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import org.json.JSONObject;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/** Local, explicitly selected stream copy. Never modifies the input or downloads data. */
final class LocalConversion {
 interface Progress {void show(String message);}
 private static final ReentrantLock RUN_LOCK=new ReentrantLock();
 private static final long DISK_CHECK=64L*1024*1024;
 private static final class Tracks {
  final List<String> mimes=new ArrayList<>();
  int rotation=0;
  Tracks(MediaExtractor e) throws IOException {
   if(e.getDrmInitData()!=null)throw new IOException("Защищённые дорожки не поддерживаются");
   for(int i=0;i<e.getTrackCount();i++){
    MediaFormat f=e.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);mimes.add(mime);
    if(mime!=null&&mime.startsWith("video/")&&f.containsKey(MediaFormat.KEY_ROTATION))rotation=f.getInteger(MediaFormat.KEY_ROTATION);
   }
  }
 }
 static List<ConversionPolicy.Mode> inspect(Context c,Uri uri,String name) throws IOException {
  MediaExtractor e=new MediaExtractor();
  try{
   e.setDataSource(c,uri,null);Tracks t=new Tracks(e);
   return ConversionPolicy.choices(t.mimes,ConversionPolicy.extension(name),t.rotation);
  }finally{e.release();}
 }
 private static void check(ConversionPolicy.Control control) throws IOException {
  if(control.cancelled())throw new IOException("Преобразование отменено");
 }
 private static File root(Context c) throws IOException {
  File dir=new File(c.getCacheDir(),"vidlode-conversion");
  if(!dir.isDirectory()&&!dir.mkdir())throw new IOException("Не удалось создать временную папку");
  if(Files.isSymbolicLink(dir.toPath())||!dir.getCanonicalFile().getParentFile().equals(c.getCacheDir().getCanonicalFile()))
   throw new IOException("Некорректная временная папка");
  return dir;
 }
 private static void clean(File dir){
  File[] files=dir.listFiles();if(files==null)return;
  for(File f:files)if(f.getName().matches("convert-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.tmp")&&Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS))
   try{Files.deleteIfExists(f.toPath());}catch(IOException ignored){}
 }
 static void cleanStale(Context c){
  if(!RUN_LOCK.tryLock())return;
  try{clean(root(c));}catch(Exception ignored){}finally{RUN_LOCK.unlock();}
 }
 private static long size(Context c,Uri uri) throws IOException {
  try(ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(uri,"r")){
   if(fd==null)throw new IOException("Файл недоступен");return fd.getStatSize();
  }
 }
 private static String displayName(ContentResolver r,Uri uri) throws IOException {
  try(Cursor q=r.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
   if(q!=null&&q.moveToFirst())return q.getString(0);
  }
  throw new IOException("Не удалось подтвердить имя файла");
 }
 private static int container(ConversionPolicy.Mode mode){
  if(mode.ext.equals("webm"))return MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM;
  if(mode.ext.equals("opus"))return MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG;
  return MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4;
 }
 private static List<String> remux(Context c,Uri source,String sourceName,File staged,ConversionPolicy.Mode mode,ConversionPolicy.Control control,Progress progress) throws IOException {
  MediaExtractor e=new MediaExtractor();MediaMuxer mux=null;
  try{
   e.setDataSource(c,source,null);Tracks t=new Tracks(e);
   if(!ConversionPolicy.choices(t.mimes,ConversionPolicy.extension(sourceName),t.rotation).contains(mode))throw new IOException("Дорожки исходного файла изменились");
   int count=t.mimes.size();int[] mapped=new int[count];Arrays.fill(mapped,-1);boolean[] written=new boolean[count];
   List<String> expected=new ArrayList<>();
   mux=new MediaMuxer(staged.getAbsolutePath(),container(mode));
   if(mode.video()&&mode.ext.equals("mp4")&&t.rotation!=0)mux.setOrientationHint(t.rotation);
   long duration=0;
   for(int i=0;i<count;i++){
    String m=t.mimes.get(i);
    if(m==null||!(mode.video()&&m.startsWith("video/")||mode.audio()&&m.startsWith("audio/")))continue;
    MediaFormat f=e.getTrackFormat(i);mapped[i]=mux.addTrack(f);e.selectTrack(i);expected.add(m);
    if(f.containsKey(MediaFormat.KEY_DURATION))duration=Math.max(duration,f.getLong(MediaFormat.KEY_DURATION));
   }
   if(expected.isEmpty())throw new IOException("Нет выбранных дорожек");
   check(control);mux.start();
   ByteBuffer buf=ByteBuffer.allocateDirect(1024*1024);MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
   long copied=0,lastCheck=0,lastUpdate=0,maxPts=0;
   while(e.getSampleTrackIndex()>=0){
    check(control);int i=e.getSampleTrackIndex(),flags=e.getSampleFlags();long pts=e.getSampleTime(),n=e.getSampleSize();
    if(i>=count||mapped[i]<0||!ConversionPolicy.sample(n,pts,(flags&MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0,(flags&MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME)!=0))throw new IOException("Некорректный или защищённый медиасэмпл");
    if(n>buf.capacity())buf=ByteBuffer.allocateDirect((int)Math.min(32L*1024*1024,Math.max(n,2L*buf.capacity())));
    buf.clear();int read=e.readSampleData(buf,0);if(read!=n)throw new IOException("Неполный медиасэмпл");
    info.set(0,read,pts,(flags&MediaExtractor.SAMPLE_FLAG_SYNC)!=0?MediaCodec.BUFFER_FLAG_KEY_FRAME:0);
    mux.writeSampleData(mapped[i],buf,info);written[i]=true;copied+=read;maxPts=Math.max(maxPts,pts);e.advance();
    if(copied-lastCheck>=DISK_CHECK){lastCheck=copied;if(new StatFs(staged.getParent()).getAvailableBytes()<ConversionPolicy.RESERVE)throw new IOException("Недостаточно места для преобразования");}
    long now=SystemClock.elapsedRealtime();
    if(now-lastUpdate>=300){lastUpdate=now;progress.show("Переупаковка"+(duration>0?" · "+Math.min(99,(int)(100.0*maxPts/duration))+"%":"…"));}
   }
   for(int i=0;i<count;i++)if(mapped[i]>=0&&!written[i])throw new IOException("Пустая дорожка");
   check(control);mux.stop();return expected;
  }finally{try{if(mux!=null)mux.release();}finally{e.release();}}
 }
 private static void verify(Context c,Uri uri,List<String> expected) throws IOException {
  MediaExtractor e=new MediaExtractor();
  try{
   e.setDataSource(c,uri,null);Tracks t=new Tracks(e);List<String> actual=new ArrayList<>(t.mimes),wanted=new ArrayList<>(expected);
   if(actual.contains(null))throw new IOException("Неизвестная дорожка результата");
   Collections.sort(actual);Collections.sort(wanted);
   if(!actual.equals(wanted))throw new IOException("Дорожки результата не соответствуют выбору");
   for(int i=0;i<e.getTrackCount();i++){
    e.selectTrack(i);e.seekTo(0,MediaExtractor.SEEK_TO_CLOSEST_SYNC);
    if(e.getSampleTrackIndex()!=i||e.getSampleSize()<=0)throw new IOException("Пустая дорожка результата");
    e.unselectTrack(i);
   }
  }finally{e.release();}
 }
 private static void verifyEncoded(Context c,Uri uri,TranscodePolicy.Request request,TranscodeEngine.Source input) throws IOException {
  MediaExtractor e=new MediaExtractor();
  try{
   e.setDataSource(c,uri,null);long actual=0;
   for(int i=0;i<e.getTrackCount();i++){
    MediaFormat f=e.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);
    if(f.containsKey(MediaFormat.KEY_DURATION))actual=Math.max(actual,f.getLong(MediaFormat.KEY_DURATION));
    if(request.mode.video()&&mime!=null&&mime.startsWith("video/")){
     int w=f.getInteger(MediaFormat.KEY_WIDTH),h=f.getInteger(MediaFormat.KEY_HEIGHT);
     if(!((w==request.width&&h==request.height)||(w==request.height&&h==request.width)))throw new IOException("Размер кадра результата не совпадает с выбранным");
    }
   }
   long expected=input.duration(request.mode);
   if(actual<=0||Math.abs((double)actual-expected)>Math.max(3_000_000,expected*.03))throw new IOException("Длительность результата не соответствует исходной");
  }finally{e.release();}
 }
 static String run(Context c,JSONObject source,ConversionPolicy.Mode mode,String folder,ConversionPolicy.Control control,Progress progress) throws Exception {
  return runInternal(c,source,mode,null,folder,control,progress);
 }
 static String runEncoded(Context c,JSONObject source,TranscodePolicy.Request request,String folder,ConversionPolicy.Control control,Progress progress) throws Exception {
  return runInternal(c,source,null,request,folder,control,progress);
 }
 private static String runInternal(Context c,JSONObject source,ConversionPolicy.Mode mode,TranscodePolicy.Request request,String folder,ConversionPolicy.Control control,Progress progress) throws Exception {
  if(!RUN_LOCK.tryLock())throw new IOException("Другое преобразование уже выполняется");
  File staged=null;Uri dest=null;boolean owned=false,committed=false,publication=false;
  ContentResolver resolver=c.getContentResolver();
  long started=SystemClock.elapsedRealtime();
  try{
   Uri input=Uri.parse(source.getString("uri"));
   if(!"content".equals(input.getScheme())&&!"file".equals(input.getScheme()))throw new IOException("Нужен локальный файл");
   if(!HistoryStore.bundleCurrent(c,source))throw new IOException("Запись изменилась");
   check(control);File dir=root(c);clean(dir);
   long bytes=size(c,input);
   TranscodeEngine.Source inputInfo=null;long need=bytes;
   if(request!=null){inputInfo=TranscodeEngine.inspect(c,input);TranscodeEngine.validate(inputInfo,request);need=request.estimate(inputInfo.duration(request.mode));}
   if(bytes<=0||!ConversionPolicy.enough(new StatFs(dir.getPath()).getAvailableBytes(),need))throw new IOException("Недостаточно места или неизвестен размер исходного файла");
   FolderAccess.verify(c,folder);
   if(request==null){
    progress.show("Ожидание обработки…");
    while(!DownloadService.PUBLICATION_LOCK.tryLock(1,TimeUnit.SECONDS))check(control);
    publication=true;check(control);
   }
   // Reserve a uniquely named private staging file; never reuse queue partials.
   UUID token=UUID.randomUUID();staged=new File(dir,"convert-"+token+".tmp");
   if(!staged.createNewFile())throw new IOException("Не удалось создать временный файл");
   progress.show(request==null?"Переупаковка…":"Перекодирование…");
   List<String> expected=request==null?remux(c,input,source.getString("name"),staged,mode,control,progress):
    TranscodeEngine.encode(c,input,staged,inputInfo,request,control,progress);
   check(control);long length=staged.length();
   if(length<=0)throw new IOException("Пустой результат");
   verify(c,Uri.fromFile(staged),expected);
   if(request!=null){
    verifyEncoded(c,Uri.fromFile(staged),request,inputInfo);
    progress.show("Ожидание сохранения…");
    while(!DownloadService.PUBLICATION_LOCK.tryLock(1,TimeUnit.SECONDS))check(control);
    publication=true;check(control);
   }
   if(folder.isEmpty()){
    File download=Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
    File base=download.exists()?download:Environment.getExternalStorageDirectory();
    if(!ConversionPolicy.enough(new StatFs(base.getPath()).getAvailableBytes(),length))throw new IOException("Недостаточно места для сохранения результата");
   }
   check(control);progress.show("Сохранение нового файла…");
   String name=request==null?ConversionPolicy.outputName(source.getString("name"),mode,token):request.outputName(source.getString("name"),token);
   MediaSpec spec=request==null?mode.spec():request.mode.spec();
   if(folder.isEmpty()){
    ContentValues cv=new ContentValues();cv.put(MediaStore.Downloads.DISPLAY_NAME,name);cv.put(MediaStore.Downloads.MIME_TYPE,spec.mime);cv.put(MediaStore.Downloads.RELATIVE_PATH,"Download/VidLode");cv.put(MediaStore.Downloads.IS_PENDING,1);
    dest=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv);
   }else dest=DocumentsContract.createDocument(resolver,FolderAccess.document(folder),spec.mime,name);
   if(dest==null||dest.equals(input))throw new IOException("Не удалось создать отдельный файл");
   // Unique requested filename and exact provider name, never open the original for writing.
   if(!name.equals(displayName(resolver,dest)))throw new IOException("Провайдер изменил имя результата; проверьте папку");owned=true;
   try(InputStream in=new FileInputStream(staged);OutputStream out=resolver.openOutputStream(dest,"w")){
    if(out==null)throw new IOException("Нет доступа к результату");
    byte[] buf=new byte[256*1024];int n;long written=0;
    while((n=in.read(buf))!=-1){check(control);out.write(buf,0,n);written+=n;if(written>length)throw new IOException("Размер результата изменился");}
    if(written!=length)throw new IOException("Неполный результат");
   }
   check(control);long actualSize=size(c,dest);
   if(actualSize>=0&&actualSize!=length)throw new IOException("Размер сохранённого файла не совпадает");
   verify(c,dest,expected);
   if(request!=null)verifyEncoded(c,dest,request,inputInfo);
   JSONObject metadata=FileMetadata.read(c,dest);
   if(!control.commit())throw new IOException("Преобразование отменено");
   if(folder.isEmpty()){
    ContentValues done=new ContentValues();done.put(MediaStore.Downloads.IS_PENDING,0);
    if(resolver.update(dest,done,null,null)<=0)throw new IOException("Не удалось опубликовать результат");
   }
   HistoryStore.addConversion(c,source,dest,name,length,SystemClock.elapsedRealtime()-started,spec,metadata,request==null?"Без перекодирования":"Перекодирование",request==null?"":request.label());
   committed=true;QueueDiagnostics.log(c,"local conversion completed mode="+(request==null?mode.name():"encode_"+request.mode.name())+" bytes="+length);
   return name;
  }finally{
   if(owned&&!committed)try{
    boolean removed=folder.isEmpty()?resolver.delete(dest,null,null)>0:DocumentsContract.deleteDocument(resolver,dest);
    if(!removed)QueueDiagnostics.log(c,"local conversion rollback incomplete");
   }catch(Exception e){QueueDiagnostics.log(c,"local conversion rollback incomplete");}
   if(staged!=null)try{Files.deleteIfExists(staged.toPath());}catch(IOException e){QueueDiagnostics.log(c,"local conversion staging cleanup incomplete");}
   if(publication)DownloadService.PUBLICATION_LOCK.unlock();RUN_LOCK.unlock();
  }
 }
 private LocalConversion(){}
}
