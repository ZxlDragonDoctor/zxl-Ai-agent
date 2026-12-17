import io.temporal.client.*;
import io.temporal.serviceclient.*;
import io.temporal.worker.*;
import io.temporal.common.*;
import java.util.concurrent.CountDownLatch;

/** Lab launcher only: business Workflow/Activities are loaded unchanged from ONE artifact. */
public class VersionedLessonWorker {
 static String env(String key){String value=System.getenv(key);if(value==null||value.isBlank())throw new IllegalStateException("REQUIRED_DEPLOYMENT_ENV");return value;}
 public static void main(String[] ignored)throws Exception{
  String build=env("LESSON10_BUILD_ID");
  if(!build.equals("old-b01ea0d")&&!build.equals("new-review-v1"))throw new IllegalArgumentException("FIXED_BUILD_REQUIRED");
  WorkerOptions options;
  if(build.equals("new-review-v1"))options=(WorkerOptions)Class.forName("com.zxl.lesson10.WorkerDeploymentConfiguration")
    .getMethod("fromEnvironment",java.util.Map.class).invoke(null,System.getenv());
  else options=WorkerOptions.newBuilder().setDeploymentOptions(WorkerDeploymentOptions.newBuilder()
    .setUseVersioning(true).setVersion(new WorkerDeploymentVersion(env("LESSON10_DEPLOYMENT_NAME"),build))
    .setDefaultVersioningBehavior(VersioningBehavior.PINNED).build()).build();
  var service=WorkflowServiceStubs.newServiceStubs(WorkflowServiceStubsOptions.newBuilder().setTarget(env("LESSON10_TEMPORAL_TARGET")).build());
  var client=WorkflowClient.newInstance(service,WorkflowClientOptions.newBuilder().setNamespace(env("LESSON10_TEMPORAL_NAMESPACE")).setIdentity("lesson10-"+build).build());
  var storeClass=Class.forName("com.zxl.lesson10.PgTicketStore");
  Object store=storeClass.getConstructor(String.class,String.class,String.class).newInstance(env("LESSON10_PG_URL"),env("LESSON10_PG_USER"),env("LESSON10_PG_PASSWORD"));
  storeClass.getMethod("migrate").invoke(store);
  var factory=WorkerFactory.newInstance(client);var worker=factory.newWorker(env("LESSON10_TASK_QUEUE"),options);
  worker.registerWorkflowImplementationTypes(Class.forName("com.zxl.lesson10.TicketWorkflowImpl"));
  Object activities=Class.forName("com.zxl.lesson10.ControlledTicketActivities").getConstructor(storeClass,boolean.class).newInstance(store,false);
  if(build.equals("old-b01ea0d"))worker.registerActivitiesImplementations(activities);
  else worker.registerActivitiesImplementations(activities,Class.forName("com.zxl.lesson10.ControlledDraftReviewActivities").getConstructor().newInstance());
  Runtime.getRuntime().addShutdownHook(new Thread(()->{factory.shutdown();service.shutdown();}));
  factory.start();System.out.println("VERSIONED_WORKER_READY "+build);new CountDownLatch(1).await();
 }
}
