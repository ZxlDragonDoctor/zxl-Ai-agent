package com.zxl.zxlaiagent.security;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ServiceExecutionContractTest {
 @Test void trustedDelegationMustExposeRecoveredContextWithoutChangingLegacyConsume() throws Exception {
  assertEquals(ActorRef.class,ServiceCallAuthorizer.class.getMethod("consume",String.class,String.class,String.class,String.class).getReturnType());
  assertNotNull(ServiceCallAuthorizer.class.getMethod("consumeDelegation",String.class,String.class,String.class,String.class));
 }
}
