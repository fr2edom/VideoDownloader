package ru.home.video;
import android.content.Context;
import android.net.Uri;
import android.media.*;
import org.json.JSONObject;

/** Read actual local tracks, never the current network or assumed codecs. */
final class FileMetadata {
 static JSONObject read(Context c,Uri uri){
  JSONObject result=new JSONObject();if(uri==null)return result;
  MediaMetadataRetriever r=null;
  try{r=new MediaMetadataRetriever();
   r.setDataSource(c,uri);
   put(result,"duration",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
   put(result,"width",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
   put(result,"height",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
   put(result,"bitrate",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE));
   put(result,"container",r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE));
  }catch(Exception ignored){}finally{try{if(r!=null)r.release();}catch(Exception ignored){}}
  MediaExtractor e=null;
  try{e=new MediaExtractor();
   e.setDataSource(c,uri,null);
   for(int i=0;i<e.getTrackCount();i++){
    MediaFormat f=e.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);
    if(mime==null)continue;
    if(mime.startsWith("video/")&&!result.has("video")){
     put(result,"video",mime);if(f.containsKey(MediaFormat.KEY_FRAME_RATE)){
      try{put(result,"fps",String.valueOf(f.getInteger(MediaFormat.KEY_FRAME_RATE)));}catch(Exception ex){try{put(result,"fps",String.valueOf(f.getFloat(MediaFormat.KEY_FRAME_RATE)));}catch(Exception ignored){}}
     }
    }else if(mime.startsWith("audio/")&&!result.has("audio"))put(result,"audio",mime);
   }
  }catch(Exception ignored){}finally{try{if(e!=null)e.release();}catch(Exception ignored){}}
  return result;
 }
 private static void put(JSONObject j,String key,String value){if(value!=null&&!value.isEmpty())try{j.put(key,value);}catch(Exception ignored){}}
}
