package ru.home.video;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.FrameDropEffect;
import androidx.media3.effect.Presentation;
import androidx.media3.transformer.*;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@UnstableApi
final class TranscodeEngine {
 static final class Source {
  int videos,audios,width,height,channels,sampleRate;
  float fps;
  long videoDuration,audioDuration;
  boolean videoDecode,audioDecode;
  final boolean avc=hasEncoder("video/avc"),aac=hasEncoder("audio/mp4a-latm");
  List<TranscodePolicy.Mode> modes(){
   List<TranscodePolicy.Mode> result=TranscodePolicy.choices(videoDecode? videos:0,audioDecode? audios:0,channels,Mp3Encoder.available());
   // AV conversion must never silently omit an ambiguous or unsupported audio track.
   result.removeIf(m->m.video()&&(!avc||width<2||height<2)||m.audio()&&m!=TranscodePolicy.Mode.MP3&&!aac||duration(m)<=0);
   return result;
  }
  long duration(TranscodePolicy.Mode m){return Math.max(m.video()?videoDuration:0,m.audio()?audioDuration:0);}
 }
 private static boolean hasEncoder(String mime){
  for(MediaCodecInfo codec:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos())if(codec.isEncoder())
   for(String type:codec.getSupportedTypes())if(mime.equalsIgnoreCase(type))return true;
  return false;
 }
 private static boolean canDecode(MediaFormat f){
  try{return new MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(f)!=null;}
  catch(RuntimeException e){return false;}
 }
 private static int integer(MediaFormat f,String key){try{return f.getInteger(key);}catch(Exception e){return 0;}}
 private static long duration(MediaFormat f){try{return Math.max(0,f.getLong(MediaFormat.KEY_DURATION));}catch(Exception e){return 0;}}
 static Source inspect(Context c,Uri uri) throws IOException {
  MediaExtractor e=new MediaExtractor();
  try{
   e.setDataSource(c,uri,null);if(e.getDrmInitData()!=null)throw new IOException("Защищённые дорожки не поддерживаются");
   Source s=new Source();
   for(int i=0;i<e.getTrackCount();i++){
    MediaFormat f=e.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);
    if(mime==null)continue;
    if(mime.startsWith("video/")){
     s.videos++;s.width=integer(f,MediaFormat.KEY_WIDTH);s.height=integer(f,MediaFormat.KEY_HEIGHT);
     int rotation=integer(f,MediaFormat.KEY_ROTATION);
     if(rotation==90||rotation==270){int tmp=s.width;s.width=s.height;s.height=tmp;}
     try{s.fps=f.getFloat(MediaFormat.KEY_FRAME_RATE);}catch(Exception ex){s.fps=integer(f,MediaFormat.KEY_FRAME_RATE);}
     s.videoDuration=duration(f);s.videoDecode=canDecode(f);
    }else if(mime.startsWith("audio/")){
     s.audios++;s.channels=integer(f,MediaFormat.KEY_CHANNEL_COUNT);s.sampleRate=integer(f,MediaFormat.KEY_SAMPLE_RATE);
     s.audioDuration=duration(f);s.audioDecode=canDecode(f);
    }
   }
   return s;
  }finally{e.release();}
 }
 static void checkEnvironment(Context c,File target,ConversionPolicy.Control control) throws IOException {
  if(control.cancelled())throw new IOException("Преобразование отменено");
  PowerManager power=(PowerManager)c.getSystemService(Context.POWER_SERVICE);
  if(power!=null&&power.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE)throw new IOException("Перекодирование остановлено из-за нагрева устройства");
  if(new StatFs(target.getParent()).getAvailableBytes()<ConversionPolicy.RESERVE)throw new IOException("Недостаточно места для перекодирования");
 }
 static void validate(Source s,TranscodePolicy.Request r) throws IOException {
  if(!s.modes().contains(r.mode))throw new IOException("Исходные дорожки или кодеки устройства не поддерживают выбранный режим");
  if(r.mode.video()&&(r.width>s.width||r.height>s.height||Math.abs(r.width/(double)r.height-s.width/(double)s.height)>Math.max(.02,2.0/r.height)))throw new IOException("Недопустимое разрешение");
  if(r.mode==TranscodePolicy.Mode.MP3&&!TranscodePolicy.contains(TranscodePolicy.mp3Bitrates(s.sampleRate),r.audioKbps))throw new IOException("Битрейт MP3 недоступен для этой частоты");
 }
 static List<String> encode(Context c,Uri source,File target,Source input,TranscodePolicy.Request r,ConversionPolicy.Control control,LocalConversion.Progress progress) throws IOException {
  validate(input,r);checkEnvironment(c,target,control);
  if(r.mode==TranscodePolicy.Mode.MP3){
   Mp3Encoder.encode(c,source,target,r.audioKbps,control,progress);return List.of("audio/mpeg");
  }
  // All Transformer API calls are confined to its own Looper. The existing library worker waits until cancellation/completion has released the encoder.
  HandlerThread thread=new HandlerThread("VidLode-encoder",android.os.Process.THREAD_PRIORITY_BACKGROUND);thread.start();
  Handler handler=new Handler(thread.getLooper());CountDownLatch done=new CountDownLatch(1);
  AtomicReference<Throwable> failure=new AtomicReference<>();
  AtomicReference<Transformer> active=new AtomicReference<>();
  handler.post(()->{
   try{
    checkEnvironment(c,target,control);
    DefaultEncoderFactory.Builder encoder=new DefaultEncoderFactory.Builder(c).setEnableFallback(false);
    if(r.mode.video())encoder.setRequestedVideoEncoderSettings(new VideoEncoderSettings.Builder().setBitrate(r.videoKbps*1000).build());
    if(r.mode.audio())encoder.setRequestedAudioEncoderSettings(new AudioEncoderSettings.Builder().setBitrate(r.audioKbps*1000).build());
    Transformer.Builder builder=new Transformer.Builder(c).setLooper(thread.getLooper()).setUsePlatformDiagnostics(false).setEncoderFactory(encoder.build());
    if(r.mode.video())builder.setVideoMimeType(MimeTypes.VIDEO_H264);
    if(r.mode.audio())builder.setAudioMimeType(MimeTypes.AUDIO_AAC);
    builder.addListener(new Transformer.Listener(){
     @Override public void onCompleted(Composition composition,ExportResult result){done.countDown();}
     @Override public void onError(Composition composition,ExportResult result,ExportException error){failure.set(error);done.countDown();}
     @Override public void onFallbackApplied(Composition composition,TransformationRequest before,TransformationRequest after){
      failure.compareAndSet(null,new IOException("Устройство запросило другие параметры кодирования"));
     }
    });
    Transformer transformer=builder.build();active.set(transformer);
    List<Effect> effects=new ArrayList<>();
    if(r.mode.video()){
     effects.add(Presentation.createForWidthAndHeight(r.width,r.height,Presentation.LAYOUT_SCALE_TO_FIT));
     if(r.fps>0)effects.add(FrameDropEffect.createDefaultFrameDropEffect(r.fps));
    }
    EditedMediaItem item=new EditedMediaItem.Builder(MediaItem.fromUri(source))
     .setRemoveAudio(!r.mode.audio()).setRemoveVideo(!r.mode.video())
     .setEffects(new Effects(Collections.emptyList(),effects)).build();
    transformer.start(item,target.getAbsolutePath());
    ProgressHolder holder=new ProgressHolder();
    handler.post(new Runnable(){
     @Override public void run(){
      if(done.getCount()==0)return;
      try{
       checkEnvironment(c,target,control);
       if(failure.get()!=null)throw new IOException("Запрошенные параметры не поддерживаются");
       int state=transformer.getProgress(holder);
       progress.show("Перекодирование"+(state==Transformer.PROGRESS_STATE_AVAILABLE?" · "+holder.progress+"%":"…"));
       handler.postDelayed(this,500);
      }catch(Exception e){
       failure.compareAndSet(null,e);
       try{transformer.cancel();}finally{done.countDown();}
      }
     }
    });
   }catch(Throwable e){
    failure.set(e);
    try{if(active.get()!=null)active.get().cancel();}catch(RuntimeException ignored){}
    finally{done.countDown();}
   }
  });
  boolean interrupted=false;
  try{
   while(true)try{if(done.await(1,TimeUnit.SECONDS))break;}catch(InterruptedException e){interrupted=true;control.cancel();}
  }finally{handler.removeCallbacksAndMessages(null);thread.quitSafely();if(interrupted)Thread.currentThread().interrupt();}
  if(control.cancelled())throw new IOException("Преобразование отменено");
  Throwable error=failure.get();
  if(error!=null){
   if(error instanceof IOException)throw (IOException)error;
   QueueDiagnostics.log(c,"platform encoder error="+error.getClass().getSimpleName());
   throw new IOException("Системный кодек не смог перекодировать файл");
  }
  List<String> expected=new ArrayList<>();
  if(r.mode.video())expected.add("video/avc");if(r.mode.audio())expected.add("audio/mp4a-latm");return expected;
 }
 private TranscodeEngine(){}
}
