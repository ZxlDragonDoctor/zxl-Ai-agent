package com.zxl.lesson10;

import io.temporal.common.VersioningBehavior;
import io.temporal.common.WorkerDeploymentVersion;
import io.temporal.worker.WorkerDeploymentOptions;
import io.temporal.worker.WorkerOptions;
import java.util.Map;

/** Trusted deployment input only; business requests never select a Worker version. */
public final class WorkerDeploymentConfiguration {
 private WorkerDeploymentConfiguration() {}
 public static WorkerOptions fromEnvironment(Map<String,String> environment) {
  String deployment=environment.get("LESSON10_DEPLOYMENT_NAME");
  String build=environment.get("LESSON10_BUILD_ID");
  if(deployment==null&&build==null)return WorkerOptions.getDefaultInstance();
  // Deliberately bounded lesson identifiers; a deployment cannot contain the canonical '.' separator.
  if(deployment==null||build==null||!deployment.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")
      ||!build.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}"))
   throw new IllegalArgumentException("Complete valid lesson Worker deployment name and build ID required");
  return WorkerOptions.newBuilder().setDeploymentOptions(WorkerDeploymentOptions.newBuilder()
      .setUseVersioning(true).setVersion(new WorkerDeploymentVersion(deployment,build))
      .setDefaultVersioningBehavior(VersioningBehavior.PINNED).build()).build();
 }
}
