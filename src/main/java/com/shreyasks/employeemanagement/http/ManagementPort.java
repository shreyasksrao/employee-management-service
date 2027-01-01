package com.shreyasks.employeemanagement.http;

import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * Records the port the separate management (actuator) server actually bound, so request filters
 * can recognize management requests by the local port they arrived on. A request to the API port
 * cannot claim another local port, so this cannot be spoofed by a caller.
 */
@Component
public class ManagementPort implements ApplicationListener<WebServerInitializedEvent> {
  private volatile int port = -1;

  @Override
  public void onApplicationEvent(WebServerInitializedEvent event) {
    if ("management".equals(event.getApplicationContext().getServerNamespace())) {
      port = event.getWebServer().getPort();
    }
  }

  public boolean isManagementRequest(int localPort) {
    return port > 0 && localPort == port;
  }

  /** For tests: pretend the management server bound this port. */
  void bind(int localPort) {
    port = localPort;
  }
}
