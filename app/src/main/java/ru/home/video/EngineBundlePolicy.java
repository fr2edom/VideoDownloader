package ru.home.video;

/** Version comparison only: package integrity is verified at build/signing time. */
final class EngineBundlePolicy {
 enum Status { MATCHED, MISMATCH, UNKNOWN }
 private EngineBundlePolicy(){}
 static Status compare(String expectedEngine,String expectedEjs,boolean loaded,String actualEngine,String actualEjs){
  String expected1=EngineCheckPolicy.versionToken(expectedEngine),expected2=EngineCheckPolicy.versionToken(expectedEjs);
  String observed1=loaded?EngineCheckPolicy.versionToken(actualEngine):"",observed2=EngineCheckPolicy.versionToken(actualEjs);
  if(expected1.isEmpty()||expected2.isEmpty())return Status.UNKNOWN;
  if((!observed1.isEmpty()&&!expected1.equals(observed1))||(!observed2.isEmpty()&&!expected2.equals(observed2)))return Status.MISMATCH;
  return observed1.isEmpty()||observed2.isEmpty()?Status.UNKNOWN:Status.MATCHED;
 }
 static String message(Status status){
  switch(status){
   case MATCHED:return "Версии соответствуют сборке";
   case MISMATCH:return "Внимание: версии не соответствуют сборке";
   default:return "Соответствие версий не подтверждено";
  }
 }
}
