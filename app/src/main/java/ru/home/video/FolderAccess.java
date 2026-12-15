package ru.home.video;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.*;
final class FolderAccess {
 static String label(String folder){try{return folder.isEmpty()?"Download/VideoDownloader":DocumentsContract.getTreeDocumentId(Uri.parse(folder));}catch(Exception e){return folder;}}
 static Uri document(String folder){Uri tree=Uri.parse(folder);return DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));}
 static boolean available(Context c,String folder){if(folder.isEmpty())return true;try(Cursor q=c.getContentResolver().query(document(folder),new String[]{DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_FLAGS},null,null,null)){return q!=null&&q.moveToFirst()&&DocumentsContract.Document.MIME_TYPE_DIR.equals(q.getString(0))&&(q.getLong(1)&DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE)!=0&&c.getContentResolver().getPersistedUriPermissions().stream().anyMatch(x->x.getUri().equals(Uri.parse(folder))&&x.isWritePermission());}catch(Exception e){return false;}}
 static void verify(Context c,String folder) throws IOException {if(folder.isEmpty())return;if(!available(c,folder))throw new IOException("Папка недоступна");Uri probe=null;try{probe=DocumentsContract.createDocument(c.getContentResolver(),document(folder),"application/octet-stream",".videodownloader-check-"+java.util.UUID.randomUUID());if(probe==null)throw new IOException("Нет доступа к папке");try(OutputStream out=c.getContentResolver().openOutputStream(probe)){if(out==null)throw new IOException("Нет доступа к записи");out.write(0);}}finally{if(probe!=null&&!DocumentsContract.deleteDocument(c.getContentResolver(),probe))throw new IOException("Не удалось удалить проверочный файл");}}
}
