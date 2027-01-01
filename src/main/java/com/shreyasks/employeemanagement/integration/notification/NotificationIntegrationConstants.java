package com.shreyasks.employeemanagement.integration.notification;

/** Wire-contract values used by this application when publishing notification requests. */
public final class NotificationIntegrationConstants {

  public static final String EVENT_TYPE = "notification.requested";
  public static final int SCHEMA_VERSION = 2;
  public static final String IN_APP_CHANNEL = "IN_APP";

  private NotificationIntegrationConstants() {}
}
