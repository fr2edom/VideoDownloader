package ru.home.video;

public final class EngineCheckPolicyTest {
 private static int checks;
 private static void eq(Object expected,Object actual){
  checks++;
  if(!expected.equals(actual))throw new AssertionError("Expected "+expected+" but got "+actual);
 }
 private static void contains(String expected,String actual){
  checks++;
  if(!actual.contains(expected))throw new AssertionError("Missing "+expected+" in "+actual);
 }
 public static void main(String[] args){
  eq(true,EngineCheckPolicy.validTag("2026.12.12"));
  eq(true,EngineCheckPolicy.validTag("2026.12.12.1"));
  eq(true,EngineCheckPolicy.validTag("2028.02.29"));
  for(String tag:new String[]{"","2027.02.29","2027.13.01","2027.01.00","2027.1.01","2027.01.01-nightly","v2027.01.01","2027.01.01.1000000","2027.01.01\nSECRET","https://evil.example","1999.01.01"})eq(false,EngineCheckPolicy.validTag(tag));
  eq(false,EngineCheckPolicy.validTag(null));
  eq("current",EngineCheckPolicy.updateStatus("2026.12.12","2026.12.12"));
  eq("newer",EngineCheckPolicy.updateStatus("2026.12.12","2027.01.01"));
  eq("ahead",EngineCheckPolicy.updateStatus("2027.01.01","2026.12.12"));
  eq("newer",EngineCheckPolicy.updateStatus("2027.01.01","2027.01.01.1"));
  eq("newer",EngineCheckPolicy.updateStatus("2027.01.01.2","2027.01.01.10"));
  eq("unknown",EngineCheckPolicy.updateStatus("nightly","2027.01.01"));
  eq("unknown",EngineCheckPolicy.updateStatus("2027.01.01","nightly"));
  eq("VK Клипы",EngineCheckPolicy.sourceLabel("https://vk.com/clip-1_2?token=SECRET"));
  eq("VK Видео (тип ссылки: видео)",EngineCheckPolicy.sourceLabel("https://vkvideo.ru/video-1_2"));
  eq("OK Клипы",EngineCheckPolicy.sourceLabel("https://ok.ru/clip/123"));
  eq("OK Видео (тип ссылки: видео)",EngineCheckPolicy.sourceLabel("https://ok.ru/video/123"));
  eq("RuTube",EngineCheckPolicy.sourceLabel("https://rutube.ru/video/0123456789abcdef/"));
  eq("Vimeo",EngineCheckPolicy.sourceLabel("https://vimeo.com/123"));
  eq("TikTok",EngineCheckPolicy.sourceLabel("https://vm.tiktok.com/AbCd/"));
  eq("YouTube",EngineCheckPolicy.sourceLabel("https://youtu.be/abcdefghijk"));
  eq("Dailymotion",EngineCheckPolicy.sourceLabel("https://dai.ly/abcd"));
  eq("Неизвестный источник",EngineCheckPolicy.sourceLabel("https://other.example/SECRET"));
  contains("Загрузка не проверялась",EngineCheckPolicy.probeStatus("success",3));
  contains("Ошибка проверки",EngineCheckPolicy.probeStatus("success",0));
  contains("Не поддерживается",EngineCheckPolicy.probeStatus("source_deferred",0));
  contains("Не поддерживается",EngineCheckPolicy.probeStatus("source_removed",0));
  contains("Не поддерживается",EngineCheckPolicy.probeStatus("collection",0));
  contains("Доступность не подтверждена",EngineCheckPolicy.probeStatus("timeout",0));
  contains("Доступность не подтверждена",EngineCheckPolicy.probeStatus("dns",0));
  contains("Ошибка проверки",EngineCheckPolicy.probeStatus("protected",0));
  contains("Ошибка проверки",EngineCheckPolicy.probeStatus("queue_busy",0));
  contains("отменена",EngineCheckPolicy.probeStatus("cancelled",0));
  eq(false,EngineCheckPolicy.probeStatus("SECRET",0).contains("SECRET"));
  eq("source_deferred",SearchDiagnostics.operationPreflight("https://youtu.be/abcdefghijk"));
  eq("source_removed",SearchDiagnostics.operationPreflight("https://dai.ly/abcd"));
  eq("invalid",SearchDiagnostics.operationPreflight("https://other.example/video"));
  System.out.println("EngineCheckPolicy: "+checks+"/"+checks+" passed");
 }
}
