package com.zxl.zxlaiagent.security.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Explicit classroom status; no authentication authority or login/logout routes. */
@RestController
@RequestMapping("/auth")
@ConditionalOnProperty(name="agent.security.mode",havingValue="legacy-demo",matchIfMissing=true)
public final class LegacyAuthStatusController {
 @JsonInclude(JsonInclude.Include.ALWAYS)
 public record DemoStatus(String mode,boolean authenticated,Object principal,String csrfToken) {}

 @GetMapping("/status")
 public DemoStatus status(HttpServletResponse response) {
  response.setHeader("Cache-Control","no-store");
  return new DemoStatus("legacy-demo",false,null,null);
 }
}
