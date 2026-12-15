package com.zxl.lesson10;

import io.temporal.api.enums.v1.WorkflowIdReusePolicy;
import io.temporal.client.*;
import io.temporal.serviceclient.*;
import io.temporal.worker.WorkerFactory;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;

/** Standalone lesson entry. It never starts the root Spring Boot app or its scheduler. */
public final class DemoMain {
    public static final String QUEUE="lesson10-demo-v1";
    static String taskQueue(String configured) {
        String queue=configured==null?QUEUE:configured;
        if(!queue.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}"))throw new IllegalArgumentException("Invalid trusted lesson task queue");
        return queue;
    }
    static String env(String key,String fallback) { return System.getenv().getOrDefault(key,fallback); }
    static String required(String key) {
        String value=System.getenv(key);
        if(value==null || value.isBlank()) throw new IllegalArgumentException("Required environment variable: "+key);
        return value;
    }
    public static void main(String[] args) throws Exception {
        if(args.length<1) throw new IllegalArgumentException("worker | start <operationId> [seconds] | status/confirm/cancel/result/history <operationId>");
        String queue=taskQueue(System.getenv("LESSON10_TASK_QUEUE"));
        var workerOptions="worker".equals(args[0])?WorkerDeploymentConfiguration.fromEnvironment(System.getenv()):null;
        WorkflowServiceStubs service=WorkflowServiceStubs.newServiceStubs(WorkflowServiceStubsOptions.newBuilder()
            .setTarget(env("LESSON10_TEMPORAL_TARGET","127.0.0.1:17333")).build());
        try {
            WorkflowClient client=WorkflowClient.newInstance(service,WorkflowClientOptions.newBuilder()
                .setNamespace(env("LESSON10_TEMPORAL_NAMESPACE","lesson10-demo")).build());
            if("worker".equals(args[0])) {
                PgTicketStore store=new PgTicketStore(required("LESSON10_PG_URL"),required("LESSON10_PG_USER"),required("LESSON10_PG_PASSWORD"));
                store.migrate();
                WorkerFactory factory=WorkerFactory.newInstance(client);
                var worker=factory.newWorker(queue,workerOptions);
                worker.registerWorkflowImplementationTypes(TicketWorkflowImpl.class);
                worker.registerActivitiesImplementations(new ControlledTicketActivities(store,Boolean.parseBoolean(env("LESSON10_LOSE_FIRST_RESPONSE","false")),PostCommitPause.fromEnvironment(System.getenv(),java.nio.file.Path.of("target"))),
                    new ControlledDraftReviewActivities());
                Runtime.getRuntime().addShutdownHook(new Thread(factory::shutdown));
                factory.start(); System.out.println("Lesson 10 Worker ready: "+queue);
                new CountDownLatch(1).await(); return;
            }
            if(args.length<2) throw new IllegalArgumentException("An operationId is required");
            String id="lesson10-"+args[1];
            if("start".equals(args[0])) {
                long seconds=args.length>2?Long.parseLong(args[2]):300;
                if(seconds<1 || seconds>3600) throw new IllegalArgumentException("Deadline must be 1..3600 seconds");
                var workflow=client.newWorkflowStub(TicketWorkflow.class,WorkflowOptions.newBuilder().setWorkflowId(id)
                    .setTaskQueue(queue).setWorkflowIdReusePolicy(WorkflowIdReusePolicy.WORKFLOW_ID_REUSE_POLICY_REJECT_DUPLICATE)
                    .setWorkflowExecutionTimeout(Duration.ofSeconds(seconds+60)).build());
                var execution=WorkflowClient.start(workflow::run,new Request(args[1],"Lesson 10 controlled draft","Await explicit demo confirmation",System.currentTimeMillis()+seconds*1000,1));
                System.out.println(execution); return;
            }
            var workflow=client.newWorkflowStub(TicketWorkflow.class,id);
            switch(args[0]) {
                case "status" -> System.out.println(workflow.status());
                case "confirm" -> { workflow.confirm(args[1]); System.out.println("Confirmation signal sent (query status for its effect)"); }
                case "cancel" -> { WorkflowStub.fromTyped(workflow).cancel(); System.out.println("Cancellation requested; committed writes are retained"); }
                case "result" -> System.out.println(WorkflowStub.fromTyped(workflow).getResult(Outcome.class));
                case "history" -> System.out.println(client.fetchHistory(id).toJson(true));
                default -> throw new IllegalArgumentException("Unknown lesson-10 command");
            }
        } finally { service.shutdown(); }
    }
}
