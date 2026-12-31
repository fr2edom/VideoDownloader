package ru.home.video;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.StatFs;
import android.os.SystemClock;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Decode only the selected audio track and stream PCM16 into the pinned LAME encoder. */
final class Mp3Encoder {
 private static final boolean AVAILABLE;
 static {
  boolean loaded=false;
  try{System.loadLibrary("mp3lame");System.loadLibrary("vidlode_mp3");loaded=true;}
  catch(LinkageError e){android.util.Log.w("VidLode","MP3 encoder unavailable");}
  AVAILABLE=loaded;
 }
 static boolean available(){return AVAILABLE;}
 private static native long openNative(int rate,int channels,int kbps) throws IOException;
 private static native int encodeNative(long handle,short[] pcm,int frames,int channels,byte[] output) throws IOException;
 private static native int flushNative(long handle,byte[] output) throws IOException;
 private static native void closeNative(long handle);
 static void encode(Context c,Uri uri,File target,int kbps,ConversionPolicy.Control control,LocalConversion.Progress progress) throws IOException {
  if(!available())throw new IOException("MP3 энкодер недоступен");
  MediaExtractor e=new MediaExtractor();MediaCodec decoder=null;long handle=0;
  try(OutputStream out=new BufferedOutputStream(new FileOutputStream(target))){
   e.setDataSource(c,uri,null);
   if(e.getDrmInitData()!=null)throw new IOException("Защищённые дорожки не поддерживаются");
   int selected=-1,rate=0,channels=0;MediaFormat input=null;long duration=0;
   for(int i=0;i<e.getTrackCount();i++){
    MediaFormat f=e.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);
    if(mime!=null&&mime.startsWith("audio/")){
     if(selected!=-1)throw new IOException("Несколько аудиодорожек: выбор не поддерживается");
     selected=i;input=f;
    }
   }
   if(input==null)throw new IOException("Аудиодорожка не найдена");
   if(input.containsKey(MediaFormat.KEY_DURATION))duration=input.getLong(MediaFormat.KEY_DURATION);
   e.selectTrack(selected);input.setInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT);
   decoder=MediaCodec.createDecoderByType(input.getString(MediaFormat.KEY_MIME));
   decoder.configure(input,null,null,0);decoder.start();
   boolean inputEnded=false,outputEnded=false;long frames=0,lastWork=SystemClock.elapsedRealtime(),lastUpdate=0,lastEnvironment=0;
   MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
   short[] pcm=new short[16384];byte[] encoded=new byte[18000];
   while(!outputEnded){
    if(control.cancelled())throw new IOException("Преобразование отменено");
    long clock=SystemClock.elapsedRealtime();if(clock-lastEnvironment>=500){TranscodeEngine.checkEnvironment(c,target,control);lastEnvironment=clock;}
    if(!inputEnded){
     int slot=decoder.dequeueInputBuffer(10000);
     if(slot>=0){
      ByteBuffer b=decoder.getInputBuffer(slot);if(b==null)throw new IOException("Нет буфера декодера");
      b.clear();long sampleSize=e.getSampleSize();
      if(e.getSampleTrackIndex()<0){decoder.queueInputBuffer(slot,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputEnded=true;}
      else{
       int flags=e.getSampleFlags();long pts=e.getSampleTime();
       if(!ConversionPolicy.sample(sampleSize,pts,(flags&MediaExtractor.SAMPLE_FLAG_ENCRYPTED)!=0,(flags&MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME)!=0)||sampleSize>b.capacity())throw new IOException("Некорректный аудиосэмпл");
       int n=e.readSampleData(b,0);if(n!=sampleSize)throw new IOException("Неполный аудиосэмпл");
       decoder.queueInputBuffer(slot,0,n,pts,0);e.advance();
      }
      lastWork=SystemClock.elapsedRealtime();
     }
    }
    int index=decoder.dequeueOutputBuffer(info,10000);
    if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
     MediaFormat f=decoder.getOutputFormat();
     int r=f.getInteger(MediaFormat.KEY_SAMPLE_RATE),ch=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
     int encoding=f.containsKey(MediaFormat.KEY_PCM_ENCODING)?f.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
     if(encoding!=AudioFormat.ENCODING_PCM_16BIT||ch<1||ch>2||r<8000||r>48000||!TranscodePolicy.contains(TranscodePolicy.mp3Bitrates(r),kbps))throw new IOException("MP3: неподдерживаемые параметры декодированного звука");
     if(handle!=0&&(rate!=r||channels!=ch))throw new IOException("Параметры звука изменились");
     if(handle==0){rate=r;channels=ch;handle=openNative(rate,channels,kbps);if(handle==0)throw new IOException("Не удалось открыть MP3 энкодер");}
     lastWork=SystemClock.elapsedRealtime();
    }else if(index>=0){
     try{
      if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
       if(handle==0)throw new IOException("Не получен формат PCM");
       ByteBuffer b=decoder.getOutputBuffer(index);
       if(b==null||info.offset<0||info.size<0||info.offset>b.capacity()-info.size||info.size%(channels*2)!=0)throw new IOException("Некорректный PCM буфер");
       ByteBuffer data=b.duplicate().order(ByteOrder.nativeOrder());data.clear();data.position(info.offset);data.limit(info.offset+info.size);
       while(data.hasRemaining()){
        if(control.cancelled())throw new IOException("Преобразование отменено");
        int count=Math.min(8192,data.remaining()/(channels*2));
        for(int i=0;i<count*channels;i++)pcm[i]=data.getShort();
        int n=encodeNative(handle,pcm,count,channels,encoded);
        if(n<0||n>encoded.length)throw new IOException("Некорректный MP3 буфер");out.write(encoded,0,n);frames+=count;
       }
      }
      outputEnded=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
      lastWork=SystemClock.elapsedRealtime();
     }finally{decoder.releaseOutputBuffer(index,false);}
    }
    long now=SystemClock.elapsedRealtime();
    if(now-lastWork>30000)throw new IOException("Декодер звука перестал отвечать");
    if(now-lastUpdate>=500){
     lastUpdate=now;progress.show("Кодирование MP3"+(duration>0&&rate>0?" · "+Math.min(99,(int)(frames*100000000.0/rate/duration))+"%":"…"));
    }
   }
   if(handle==0||frames<=0)throw new IOException("Нет звуковых сэмплов");
   if(control.cancelled())throw new IOException("Преобразование отменено");
   int n=flushNative(handle,encoded);if(n<0||n>encoded.length)throw new IOException("Не удалось завершить MP3");out.write(encoded,0,n);
  }finally{
   if(handle!=0)closeNative(handle);
   if(decoder!=null){try{decoder.stop();}catch(RuntimeException ignored){}try{decoder.release();}catch(RuntimeException ignored){}}
   e.release();
  }
 }
 private Mp3Encoder(){}
}
