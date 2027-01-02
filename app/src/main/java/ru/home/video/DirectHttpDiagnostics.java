package ru.home.video;

/** Validate a fixed-alphabet IPC record before UI, persistence or logging. */
final class DirectHttpDiagnostics {
 private static final long MAX_SIZE=1L<<40;
 private final String[] p;
 private DirectHttpDiagnostics(String[] p){this.p=p;}
 private static boolean one(String value,String... options){for(String option:options)if(option.equals(value))return true;return false;}
 private static boolean field(String v,String... options){return one(v,"missing","duplicate")||one(v,options);}
 private static long number(String v,long max){
  if(v==null||!v.matches("0|[1-9][0-9]{0,12}"))return -1;
  try{long n=Long.parseLong(v);return n<=max?n:-1;}catch(NumberFormatException e){return -1;}
 }
 private static boolean range(String value){
  if(field(value,"invalid"))return true;
  if(!value.matches("bytes:[0-9]{1,13}-[0-9]{1,13}/[0-9]{1,13}"))return false;
  String[] nums=value.substring(6).split("[-/]",-1);
  long start=number(nums[0],MAX_SIZE),end=number(nums[1],MAX_SIZE),total=number(nums[2],MAX_SIZE);
  return start>=0&&start<=end&&end<total;
 }
 static DirectHttpDiagnostics parse(String raw){
  if(raw==null||raw.length()>384)return null;
  String[] p=raw.split("\\|",-1);
  if(p.length!=16||!"1".equals(p[0])||!one(p[1],"request","response","end")
   ||!one(p[2],"none","head","probe","transfer")||!one(p[3],"none","HEAD","GET")
   ||number(p[4],599)<0||number(p[4],599)>0&&number(p[4],599)<100||number(p[5],10)<0
   ||!one(p[6],"none","probe","resume")
   ||!field(p[7],"video/mp4","application/mp4","application/octet-stream","text/html","application/json","text/plain","video/webm","application/x-mpegurl","application/vnd.apple.mpegurl","application/dash+xml","other")
   ||!(field(p[8],"invalid")||number(p[8],MAX_SIZE)>=0)
   ||!field(p[9],"present")||!field(p[10],"bytes","none","other")||!range(p[11])
   ||!field(p[12],"strong","weak","other")||!field(p[13],"identity","gzip","br","deflate","other")||!field(p[14],"chunked","identity","other")
   ||!one(p[15],"none","success","unexpected_error","invalid_url","private_dns","cancelled","redirect_disabled","redirect_location_missing","redirect_limit","redirect_target_rejected","redirect_loop","http_status","duplicate_header","length_missing","length_invalid","mime_missing","binary_without_mp4","mime_incompatible","content_encoding","transfer_encoding","unexpected_range","range_mismatch","unsafe_staging","format_selection","representation_changed","insufficient_space","mp4_signature","body_incomplete","tls_certificate","tls_error","dns_error","timeout","permission","io_error"))return null;
  if("end".equals(p[1])=="none".equals(p[15]))return null;
  if("head".equals(p[2])&&!"HEAD".equals(p[3])||one(p[2],"probe","transfer")&&!"GET".equals(p[3])||"none".equals(p[2])&&!"none".equals(p[3]))return null;
  if("request".equals(p[1])&&!"0".equals(p[4]))return null;
  return new DirectHttpDiagnostics(p);
 }
 String encode(){return String.join("|",p);}
 static String safeRecord(String raw){DirectHttpDiagnostics d=parse(raw);return d==null?"":d.encode();}
 String log(){
  return "event="+p[1]+" stage="+p[2]+" method="+p[3]+" http="+p[4]+" redirects="+p[5]+" rangeRequest="+p[6]
   +" contentType="+p[7]+" contentLength="+p[8]+" disposition="+p[9]+" acceptRanges="+p[10]+" contentRange="+p[11]
   +" etag="+p[12]+" encoding="+p[13]+" transferEncoding="+p[14]+" detail="+p[15];
 }
 boolean failed(){return "end".equals(p[1])&&!"success".equals(p[15])&&!"cancelled".equals(p[15]);}
 private String reason(){
  switch(p[15]){
   case "success":return "Проверка завершена";
   case "http_status":
    switch(p[4]){case "401":return "Сервер требует авторизацию";case "403":return "Сервер отказал в доступе";case "404":return "Файл не найден";case "429":return "Слишком много запросов";default:return "Неожиданный HTTP-статус";}
   case "invalid_url":return "Недопустимый адрес";
   case "private_dns":return "Запрещённый сетевой адрес";
   case "cancelled":return "Отменено";
   case "redirect_disabled":return "Перенаправление при скачивании недопустимо";
   case "redirect_location_missing":return "Нет адреса перенаправления";
   case "redirect_limit":return "Превышен лимит перенаправлений";
   case "redirect_target_rejected":return "Адрес перенаправления не прошёл проверку безопасности или формата";
   case "redirect_loop":return "Цикл перенаправлений";
   case "duplicate_header":return "Повторяющийся HTTP-заголовок";
   case "length_missing":return "Нет Content-Length";
   case "length_invalid":return "Недопустимый Content-Length";
   case "mime_missing":return "Нет Content-Type";
   case "mime_incompatible":return "Ответ не является поддерживаемым MP4";
   case "binary_without_mp4":return "Двоичный ответ без признака MP4";
   case "content_encoding":return "Недопустимое кодирование содержимого";
   case "transfer_encoding":return "Недопустимое потоковое кодирование";
   case "unexpected_range":return "Неожиданный Content-Range";
   case "range_mismatch":return "Параметры диапазона или валидатор не совпали";
   case "representation_changed":return "Ответ файла отличается от метаданных";
   case "unsafe_staging":return "Небезопасный путь временного файла";
   case "format_selection":return "Неподдерживаемый формат";
   case "insufficient_space":return "Недостаточно места";
   case "mp4_signature":return "Содержимое не прошло проверку MP4";
   case "body_incomplete":return "Ответ прерван до получения всего файла";
   case "tls_certificate":return "Сертификат TLS не прошёл проверку";
   case "tls_error":return "Ошибка TLS";
   case "dns_error":return "Ошибка DNS";
   case "timeout":return "Истекло время ожидания";
   case "permission":return "Нет разрешения на операцию";
   case "io_error":return "Ошибка ввода-вывода или соединения";
   case "none":return "Последний этап до завершения";
   default:return "Неуточнённая ошибка прямого движка";
  }
 }
 String summary(){return reason()+("none".equals(p[3])?"":" · "+p[3])+("0".equals(p[4])?"":" · HTTP "+p[4]);}
 private static String label(String value){
  switch(value){case "missing":return "нет данных";case "duplicate":return "повторяется";case "present":return "есть";case "invalid":return "некорректный";case "other":return "другое";case "strong":return "сильный";case "weak":return "слабый";default:return value;}
 }
 String description(){
  return summary()+"\nПеренаправлений выполнено: "+p[5]
   +"\nContent-Type: "+label(p[7])+"\nContent-Length ответа: "+label(p[8])
   +"\nContent-Disposition: "+label(p[9])+"\nAccept-Ranges: "+label(p[10])
   +"\nContent-Range: "+label(p[11])+"\nETag: "+label(p[12])
   +"\nContent-Encoding: "+label(p[13])+"\nTransfer-Encoding: "+label(p[14]);
 }
 static String describe(String raw){DirectHttpDiagnostics d=parse(raw);return d==null?"":d.description();}
}
