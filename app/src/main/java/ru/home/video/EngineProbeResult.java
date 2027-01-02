package ru.home.video;

/** A bounded, privacy-safe last diagnostic result. Never stores URL or video metadata. */
final class EngineProbeResult {
 final String label,reason,version,direct;
 final int formats;
 final long time,elapsed;
 private EngineProbeResult(String label,String reason,int formats,String version,long time,long elapsed,String direct){
  this.label=label;this.reason=reason;this.formats=formats;this.version=version;this.time=time;this.elapsed=elapsed;this.direct=direct;
 }
 static EngineProbeResult create(String label,String reason,int formats,String version,long time,long elapsed){return create(label,reason,formats,version,time,elapsed,"");}
 static EngineProbeResult create(String label,String reason,int formats,String version,long time,long elapsed,String direct){
  if(!EngineCheckPolicy.knownSourceLabel(label)||time<=0)return null;
  boolean success="success".equals(reason)&&formats>0&&formats<=200000;
  String safeReason=success?"success":"success".equals(reason)?"no_formats":SearchDiagnostics.kind(reason);
  return new EngineProbeResult(label,safeReason,success?formats:0,EngineCheckPolicy.versionToken(version),time,Math.max(0,Math.min(120000,elapsed)),"Прямой HTTPS (MP4)".equals(label)?DirectHttpDiagnostics.safeRecord(direct):"");
 }
 String state(){
  if("success".equals(reason))return "Успешно";
  if("cancelled".equals(reason))return "Отменено";
  switch(reason){
   case "invalid":case "unsupported":case "collection":case "source_deferred":case "source_removed":return "Не поддерживается";
   default:return "Ошибка";
  }
 }
}
