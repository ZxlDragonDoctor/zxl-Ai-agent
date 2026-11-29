package com.zxl.lesson10;

import io.temporal.failure.ApplicationFailure;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

/** Deliberately opt-in: missing PostgreSQL never becomes an in-memory success. */
@EnabledIfEnvironmentVariable(named="LESSON10_PG_URL",matches="jdbc:postgresql:.*")
class PgTicketStoreTest {
    PgTicketStore store;
    Draft draft;
    @BeforeEach void start() throws Exception {
        store=new PgTicketStore(System.getenv("LESSON10_PG_URL"),System.getenv("LESSON10_PG_USER"),System.getenv("LESSON10_PG_PASSWORD"));
        store.migrate(); draft=new Draft("test-"+UUID.randomUUID(),"Example","Independent lesson-10 transaction",1);
    }
    @AfterEach void clean() throws Exception { if(draft!=null) PgTestSupport.clean(draft.operationId()); }
    @Test void sameOperationReturnsSameTicketAfterNewAdapter() throws Exception {
        Receipt a=store.create(draft,System.currentTimeMillis()+60_000);
        PgTicketStore reopened=new PgTicketStore(System.getenv("LESSON10_PG_URL"),System.getenv("LESSON10_PG_USER"),System.getenv("LESSON10_PG_PASSWORD"));
        Receipt b=reopened.create(draft,System.currentTimeMillis()+60_000);
        assertEquals(a.ticketId(),b.ticketId()); assertTrue(b.replayed()); assertEquals(1,store.ticketCount(draft.operationId()));
    }
    @Test void changedPayloadIsPermanentConflict() {
        store.create(draft,System.currentTimeMillis()+60_000);
        var failure=assertThrows(ApplicationFailure.class,()->store.create(new Draft(draft.operationId(),"changed","body",1),System.currentTimeMillis()+60_000));
        assertEquals("OPERATION_CONFLICT",failure.getType()); assertTrue(failure.isNonRetryable());
    }
    @Test void expirationRollsBackOperationAndTicket() {
        assertThrows(ApplicationFailure.class,()->store.create(draft,System.currentTimeMillis()-1000));
        assertEquals(0,store.ticketCount(draft.operationId()));
        assertFalse(store.create(draft,System.currentTimeMillis()+60_000).replayed());
    }
    @Test void concurrentActivitiesCommitOnlyOneBusinessWrite() throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(6);
        try {
            List<Callable<Receipt>> calls=new ArrayList<>();
            for(int i=0;i<6;i++) calls.add(()->store.create(draft,System.currentTimeMillis()+60_000));
            Set<String> ids=new HashSet<>(); for(Future<Receipt> future:pool.invokeAll(calls)) ids.add(future.get().ticketId());
            assertEquals(1,ids.size()); assertEquals(1,store.ticketCount(draft.operationId()));
        } finally { pool.shutdownNow(); }
    }
}
