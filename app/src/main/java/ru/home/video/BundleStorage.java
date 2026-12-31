package ru.home.video;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.json.JSONObject;

/** One newly allocated, never intentionally reused destination directory. */
final class BundleStorage {
 private static final String DIR_MIME=DocumentsContract.Document.MIME_TYPE_DIR;
 private final ContentResolver resolver;
 final String name;
 private final boolean mediaStore;
 Uri directory;
 private BundleStorage(Context c,String name,boolean mediaStore){
  if(!SubtitleBundle.ownedName(name))throw new IllegalArgumentException("Некорректная папка комплекта");
  resolver=c.getContentResolver();this.name=name;this.mediaStore=mediaStore;
 }
 static BundleStorage create(Context c,String folder,String mediaName){
  String token=UUID.randomUUID().toString().replace("-","").substring(0,12);
  return new BundleStorage(c,SubtitleBundle.folderName(mediaName,token),folder.isEmpty());
 }
 private static File defaultParent(){return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),"VidLode");}
 void prepare(String folder) throws IOException {
  if(mediaStore){
   // MediaStore creates the relative path when the first row is inserted.
   if(new File(defaultParent(),name).exists())throw new IOException("Папка комплекта уже существует");
   return;
  }
  directory=DocumentsContract.createDocument(resolver,FolderAccess.document(folder),DIR_MIME,name);
  if(directory==null)throw new IOException("Не удалось создать папку комплекта");
  ensureDirectory();
  try(Cursor c=children()){
   if(c.moveToFirst())throw new IOException("Папка комплекта не пуста");
  }
 }
 String directoryUri(){return directory==null?"":directory.toString();}
 Uri createFile(String fileName,String mime) throws IOException {
  if(!SubtitleBundle.safeName(fileName))throw new IOException("Некорректное имя файла");
  if(!mediaStore){
   if(directory==null)throw new IOException("Нет папки комплекта");
   return DocumentsContract.createDocument(resolver,directory,mime,fileName);
  }
  ContentValues cv=new ContentValues();
  cv.put(MediaStore.Downloads.DISPLAY_NAME,fileName);cv.put(MediaStore.Downloads.MIME_TYPE,mime);
  cv.put(MediaStore.Downloads.RELATIVE_PATH,SubtitleBundle.relativePath(name));cv.put(MediaStore.Downloads.IS_PENDING,1);
  return resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv);
 }
 void verifyFile(Uri uri,String expected) throws IOException {
  if(!existsExpected(uri,expected))throw new IOException("Не удалось подтвердить файл в папке комплекта");
 }
 private boolean isMediaUri(Uri uri){
  if(uri==null||!"content".equals(uri.getScheme())||!MediaStore.AUTHORITY.equals(uri.getAuthority()))return false;
  List<String> s=uri.getPathSegments();
  return s.size()==3&&("external".equals(s.get(0))||"external_primary".equals(s.get(0)))&&"downloads".equals(s.get(1))&&s.get(2).matches("[0-9]+");
 }
 private void ensureDirectory() throws IOException {
  if(directory==null||!"content".equals(directory.getScheme())||!DocumentsContract.isTreeUri(directory))throw new IOException("Нет доступа к папке комплекта");
  try(Cursor c=resolver.query(directory,new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE},null,null,null)){
   if(c==null||!c.moveToFirst()||!name.equals(c.getString(0))||!DIR_MIME.equals(c.getString(1)))throw new IOException("Папка комплекта изменилась или недоступна");
  }
 }
 private Cursor children() throws IOException {
  Uri childUri=DocumentsContract.buildChildDocumentsUriUsingTree(directory,DocumentsContract.getDocumentId(directory));
  Cursor c=resolver.query(childUri,new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE},null,null,null);
  if(c==null)throw new IOException("Не удалось проверить содержимое папки");
  return c;
 }
 private String childId(Uri uri) throws IOException {
  if(uri==null||directory==null||!"content".equals(uri.getScheme())||!directory.getAuthority().equals(uri.getAuthority())
   ||!DocumentsContract.isTreeUri(uri)||!DocumentsContract.getTreeDocumentId(directory).equals(DocumentsContract.getTreeDocumentId(uri)))
   throw new IOException("Файл не относится к папке комплекта");
  String id=DocumentsContract.getDocumentId(uri);
  if(id.equals(DocumentsContract.getDocumentId(directory)))throw new IOException("Нельзя удалять папку как файл");
  return id;
 }
 // False means no row/child in a successful query. Null cursor and identity mismatch fail closed.
 private boolean existsExpected(Uri uri,String expected) throws IOException {
  if(!SubtitleBundle.safeName(expected))throw new IOException("Некорректное имя файла");
  if(mediaStore){
   if(!isMediaUri(uri))throw new IOException("Некорректный адрес файла");
   try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME,MediaStore.Downloads.RELATIVE_PATH},null,null,null)){
    if(c==null)throw new IOException("Не удалось проверить файл");
    if(!c.moveToFirst())return false;
    String path=c.getString(1),wanted=SubtitleBundle.relativePath(name);
    if(!expected.equals(c.getString(0))||!(wanted.equals(path)||wanted.substring(0,wanted.length()-1).equals(path)))throw new IOException("Файл перемещён или переименован");
    return true;
   }
  }
  String id=childId(uri);ensureDirectory();
  try(Cursor c=children()){
   while(c.moveToNext())if(id.equals(c.getString(0))){
    if(!expected.equals(c.getString(1))||c.isNull(2)||DIR_MIME.equals(c.getString(2)))throw new IOException("Файл перемещён или переименован");
    return true;
   }
   return false;
  }
 }
 private void deleteFile(Uri uri) throws IOException {
  if(mediaStore){if(!isMediaUri(uri)||resolver.delete(uri,null,null)<=0)throw new IOException("Не удалось удалить файл");}
  else {childId(uri);if(!DocumentsContract.deleteDocument(resolver,uri))throw new IOException("Не удалось удалить файл");}
 }
 // Best-effort rollback of a URI returned by this publication; never delete a directory via SAF.
 boolean rollbackFile(Uri uri){
  if(uri==null)return true;
  try{
   if(mediaStore){
    if(!isMediaUri(uri))return false;
    return resolver.delete(uri,null,null)>0;
   }
   String id=childId(uri);
   try(Cursor c=children()){
    while(c.moveToNext())if(id.equals(c.getString(0))){
     if(c.isNull(2)||DIR_MIME.equals(c.getString(2)))return false;
     deleteFile(uri);return true;
    }
    return true;
   }
  }catch(Exception e){return false;}
 }
 // SAF deleteDocument(directory) may recursively delete files. Only use
 // a non-recursive filesystem deletion where a trusted local path is known.
 private File localSafParent(){
  try{
   if(directory==null||!"com.android.externalstorage.documents".equals(directory.getAuthority()))return null;
   String tree=DocumentsContract.getTreeDocumentId(directory),id=DocumentsContract.getDocumentId(directory);
   if(!tree.startsWith("primary:")||!id.equals(tree+(tree.endsWith(":")?"":"/")+name))return null;
   String rel=tree.substring("primary:".length());
   if(!rel.isEmpty())for(String component:rel.split("/",-1))if(component.isEmpty()||component.equals(".")||component.equals("..")||component.indexOf((char)92)>=0)return null;
   File base=Environment.getExternalStorageDirectory().getCanonicalFile(),parent=new File(base,rel).getCanonicalFile();
   return parent.toPath().startsWith(base.toPath())?parent:null;
  }catch(Exception e){return null;}
 }
 boolean cleanupEmpty(){
  File parent=mediaStore?defaultParent():localSafParent();
  return parent!=null&&SubtitleBundle.deleteEmpty(parent,name);
 }
 static boolean canDelete(JSONObject record){
  SubtitleSpec subs=SubtitleSpec.parse(record.optString("subtitle"));
  return SubtitleBundle.ownedName(record.optString("bundleFolder"))
   &&SubtitleBundle.pairedNames(record.optString("name"),record.optString("subtitleName"),subs)
   &&!record.optString("uri").isEmpty()&&!record.optString("subtitleUri").isEmpty()
   &&!record.optString("uri").equals(record.optString("subtitleUri"));
 }
 static boolean deletePair(Context c,JSONObject record) throws IOException {
  if(!canDelete(record))throw new IOException("Нет подтверждённого комплекта");
  String dir=record.optString("bundleDirectoryUri");
  BundleStorage location=new BundleStorage(c,record.optString("bundleFolder"),dir.isEmpty());
  if(!dir.isEmpty())location.directory=Uri.parse(dir);
  Uri video=Uri.parse(record.optString("uri")),subtitle=Uri.parse(record.optString("subtitleUri"));
  String videoName=record.optString("name"),subName=record.optString("subtitleName");
  // Check both identities before changing anything. On a partial failure the history remains.
  location.existsExpected(video,videoName);location.existsExpected(subtitle,subName);
  if(location.existsExpected(subtitle,subName))location.deleteFile(subtitle);
  if(location.existsExpected(video,videoName))location.deleteFile(video);
  if(location.existsExpected(video,videoName)||location.existsExpected(subtitle,subName))throw new IOException("Не все файлы удалены");
  return location.cleanupEmpty();
 }
}
