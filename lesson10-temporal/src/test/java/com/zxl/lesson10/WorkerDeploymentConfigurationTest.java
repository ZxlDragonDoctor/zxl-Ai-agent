package com.zxl.lesson10;

import io.temporal.client.WorkflowClient;
import io.temporal.common.VersioningBehavior;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.worker.WorkerFactory;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorkerDeploymentConfigurationTest {
 @Test void absentConfigurationKeepsExistingUnversionedWorker(){
  var options=WorkerDeploymentConfiguration.fromEnvironment(Map.of());
  assertNull(options.getDeploymentOptions());assertFalse(options.isUsingBuildIdForVersioning());
 }
 @Test void completePairEnablesPinnedDeploymentWithoutLegacyBuildIdRouting(){
  var options=WorkerDeploymentConfiguration.fromEnvironment(Map.of("LESSON10_DEPLOYMENT_NAME","lesson10-routing","LESSON10_BUILD_ID","v2.0-abc123"));
  var deployment=options.getDeploymentOptions();assertNotNull(deployment);assertTrue(deployment.isUsingVersioning());
  assertEquals("lesson10-routing",deployment.getVersion().getDeploymentName());assertEquals("v2.0-abc123",deployment.getVersion().getBuildId());
  assertEquals(VersioningBehavior.PINNED,deployment.getDefaultVersioningBehavior());assertFalse(options.isUsingBuildIdForVersioning());assertNull(options.getBuildId());
 }
 @Test void partialConfigurationNeverFallsBackToUnversioned(){
  for(var partial:List.of(Map.of("LESSON10_DEPLOYMENT_NAME","lesson10"),Map.of("LESSON10_BUILD_ID","v1")))
   assertThrows(IllegalArgumentException.class,()->WorkerDeploymentConfiguration.fromEnvironment(partial));
 }
 @Test void explicitBlankAndInvalidNamesAreRejectedRatherThanTrimmed(){
  for(String name:List.of(""," ","lesson10 ","bad.name","bad/name","bad\nname","x".repeat(65)))
   assertThrows(IllegalArgumentException.class,()->WorkerDeploymentConfiguration.fromEnvironment(Map.of("LESSON10_DEPLOYMENT_NAME",name,"LESSON10_BUILD_ID","v1")));
  for(String build:List.of(""," "," v1","bad/name","bad\nbuild","x".repeat(129)))
   assertThrows(IllegalArgumentException.class,()->WorkerDeploymentConfiguration.fromEnvironment(Map.of("LESSON10_DEPLOYMENT_NAME","lesson10","LESSON10_BUILD_ID",build)));
  assertThrows(IllegalArgumentException.class,()->WorkerDeploymentConfiguration.fromEnvironment(Map.of("LESSON10_DEPLOYMENT_NAME","","LESSON10_BUILD_ID","")));
 }
 @Test void sdkRegistersBothPinnedVersionsOnSameQueueWithoutStartingPollers(){
  var service=WorkflowServiceStubs.newLocalServiceStubs();
  var client=WorkflowClient.newInstance(service);
  var oldFactory=WorkerFactory.newInstance(client);var newFactory=WorkerFactory.newInstance(client);
  try{
   var old=oldFactory.newWorker("same-queue",WorkerDeploymentConfiguration.fromEnvironment(Map.of("LESSON10_DEPLOYMENT_NAME","lesson10","LESSON10_BUILD_ID","old")));
   var next=newFactory.newWorker("same-queue",WorkerDeploymentConfiguration.fromEnvironment(Map.of("LESSON10_DEPLOYMENT_NAME","lesson10","LESSON10_BUILD_ID","new")));
   old.registerWorkflowImplementationTypes(TicketWorkflowImpl.class);next.registerWorkflowImplementationTypes(TicketWorkflowImpl.class);
   old.registerActivitiesImplementations(new ControlledDraftReviewActivities());next.registerActivitiesImplementations(new ControlledDraftReviewActivities());
   assertEquals(old.getTaskQueue(),next.getTaskQueue());
   assertEquals("old",old.getWorkerOptions().getDeploymentOptions().getVersion().getBuildId());
   assertEquals("new",next.getWorkerOptions().getDeploymentOptions().getVersion().getBuildId());
   assertFalse(oldFactory.isStarted());assertFalse(newFactory.isStarted());
  }finally{oldFactory.shutdownNow();newFactory.shutdownNow();service.shutdownNow();}
 }
}
