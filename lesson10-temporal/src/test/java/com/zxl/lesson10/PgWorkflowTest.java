package com.zxl.lesson10;

import io.temporal.client.*;
import io.temporal.testing.TestWorkflowEnvironment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="LESSON10_PG_URL",matches="jdbc:postgresql:.*")
class PgWorkflowTest {
    @Test void committedResponseLossIsRecoveredByTemporalRetryWithoutDuplicateTicket() throws Exception {
        var store=new PgTicketStore(System.getenv("LESSON10_PG_URL"),System.getenv("LESSON10_PG_USER"),System.getenv("LESSON10_PG_PASSWORD"));
        store.migrate(); String operation="response-loss-"+UUID.randomUUID();
        try(var env=TestWorkflowEnvironment.newInstance()) {
            var worker=env.newWorker("lesson10-pg");
            worker.registerWorkflowImplementationTypes(TicketWorkflowImpl.class);
            worker.registerActivitiesImplementations(new ControlledTicketActivities(store,true),new ControlledDraftReviewActivities());
            env.start();
            var workflow=env.getWorkflowClient().newWorkflowStub(TicketWorkflow.class,WorkflowOptions.newBuilder()
                .setWorkflowId(operation).setTaskQueue("lesson10-pg").build());
            WorkflowClient.start(workflow::run,new Request(operation,"Controlled retry","Real PG commit",System.currentTimeMillis()+60_000,1));
            for(int n=0;n<100 && !"WAITING_CONFIRMATION".equals(workflow.status().state());n++) Thread.sleep(10);
            assertEquals("WAITING_CONFIRMATION",workflow.status().state());
            workflow.confirm(operation);
            assertEquals("SUCCEEDED",WorkflowStub.fromTyped(workflow).getResult(Outcome.class).state());
            assertEquals(1,store.ticketCount(operation));
            assertTrue(store.create(new Draft(operation,"Controlled retry","Real PG commit",1),System.currentTimeMillis()+60_000).replayed());
        } finally { PgTestSupport.clean(operation); }
    }
}
