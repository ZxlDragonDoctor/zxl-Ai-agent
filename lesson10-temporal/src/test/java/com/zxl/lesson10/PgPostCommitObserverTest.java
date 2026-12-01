package com.zxl.lesson10;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import static org.junit.jupiter.api.Assertions.*;
@EnabledIfEnvironmentVariable(named="LESSON10_PG_URL",matches="jdbc:postgresql:.*")
class PgPostCommitObserverTest {
 @Test void observerRunsAfterRealCommitAndReplayDoesNotPauseAgain()throws Exception{
  var store=new PgTicketStore(System.getenv("LESSON10_PG_URL"),System.getenv("LESSON10_PG_USER"),System.getenv("LESSON10_PG_PASSWORD"));store.migrate();String id="postcommit-"+UUID.randomUUID();var count=new AtomicInteger();var draft=new Draft(id,"Postcommit fixture","Controlled loss before activity return",1);
  try{
   Consumer<Receipt> observer=receipt->{count.incrementAndGet();assertFalse(receipt.replayed());assertEquals(1,store.ticketCount(id));throw new IllegalStateException("CONTROLLED_AFTER_COMMIT");};
   var ctor=assertDoesNotThrow(()->ControlledTicketActivities.class.getConstructor(PgTicketStore.class,boolean.class,Consumer.class));
   var activity=ctor.newInstance(store,false,observer);
   assertEquals("CONTROLLED_AFTER_COMMIT",assertThrows(IllegalStateException.class,()->activity.create(draft,System.currentTimeMillis()+60_000)).getMessage());
   assertEquals(1,store.ticketCount(id));assertTrue(activity.create(draft,0).replayed());assertEquals(1,count.get());assertEquals(1,store.ticketCount(id));
  }finally{PgTestSupport.clean(id);}
 }
}
