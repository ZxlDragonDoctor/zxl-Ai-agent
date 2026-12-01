package com.zxl.lesson10;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import static org.junit.jupiter.api.Assertions.*;
class PostCommitControlTest {
 @TempDir Path root;
 @Test void defaultQueueIsUnchangedAndTrustedOverrideIsBounded()throws Exception{
  var method=assertDoesNotThrow(()->DemoMain.class.getDeclaredMethod("taskQueue",String.class));method.setAccessible(true);
  assertEquals(DemoMain.QUEUE,method.invoke(null,(Object)null));assertEquals("postcommit-lab-123",method.invoke(null,"postcommit-lab-123"));
  for(String value:List.of("","bad\nqueue","x".repeat(129)))assertThrows(java.lang.reflect.InvocationTargetException.class,()->method.invoke(null,value));
 }
 @Test void pauseIsExplicitlyDisabledByDefaultAndNeverTouchesMarker()throws Exception{
  var type=assertDoesNotThrow(()->Class.forName("com.zxl.lesson10.PostCommitPause"));var method=type.getDeclaredMethod("fromEnvironment",Map.class,Path.class);method.setAccessible(true);
  @SuppressWarnings("unchecked") var disabled=(Consumer<Receipt>)method.invoke(null,Map.of(),root);
  assertDoesNotThrow(()->disabled.accept(new Receipt("ordinary-operation","ordinary-ticket",false)));try(var files=Files.list(root)){assertEquals(0,files.count());}
  assertThrows(java.lang.reflect.InvocationTargetException.class,()->method.invoke(null,Map.of("LESSON10_PAUSE_AFTER_COMMIT","true"),root));
  assertThrows(java.lang.reflect.InvocationTargetException.class,()->method.invoke(null,Map.of("LESSON10_PAUSE_AFTER_COMMIT","true","LESSON10_POST_COMMIT_MARKER",root.resolve("../outside.json").toString()),root));
 }
 @Test void enabledMarkerContainsOnlySyntheticReceiptAndPauseCanBeInterrupted()throws Exception{
  var type=Class.forName("com.zxl.lesson10.PostCommitPause");var method=type.getDeclaredMethod("fromEnvironment",Map.class,Path.class);method.setAccessible(true);
  Path marker=root.resolve("committed.json");
  @SuppressWarnings("unchecked") var hook=(Consumer<Receipt>)method.invoke(null,Map.of("LESSON10_PAUSE_AFTER_COMMIT","true","LESSON10_POST_COMMIT_MARKER",marker.toString()),root);
  String operation="postcommit-"+UUID.randomUUID(),ticket=UUID.randomUUID().toString();var pool=java.util.concurrent.Executors.newSingleThreadExecutor();
  try{
   var work=pool.submit(()->hook.accept(new Receipt(operation,ticket,false)));long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
   while(!Files.exists(marker)&&System.nanoTime()<end)Thread.sleep(10);
   assertEquals("{\"operationId\":\""+operation+"\",\"ticketId\":\""+ticket+"\"}",Files.readString(marker));assertFalse(work.isDone());
   pool.shutdownNow();assertTrue(pool.awaitTermination(2,java.util.concurrent.TimeUnit.SECONDS));
   assertThrows(java.util.concurrent.ExecutionException.class,()->work.get(1,java.util.concurrent.TimeUnit.SECONDS));
  }finally{pool.shutdownNow();assertTrue(pool.awaitTermination(2,java.util.concurrent.TimeUnit.SECONDS));}
 }
}
