package com.shreyasks.employeemanagement.integration.outbox;

/** Configuration and API values for durable notification-outbox operations. */
public final class NotificationOutboxConstants {

  public static final String ADMIN_DEAD_LETTERS_PATH =
      "/api/v1/admin/notification-outbox/dead-letters";
  public static final String REPLAY_PATH_SEGMENT = "replay";
  public static final String AUDIT_PATH_SEGMENT = "audit";
  public static final String MAX_ATTEMPTS_PROPERTY = "employee.notification-outbox.max-attempts";
  public static final int DEFAULT_MAX_ATTEMPTS = 25;
  public static final int DEFAULT_PAGE_SIZE = 50;
  public static final int MAX_PAGE_SIZE = 100;
  public static final int REQUEST_ID_MAX_LENGTH = 64;
  public static final int MIN_REPLAY_REASON_LENGTH = 10;
  public static final int MAX_REPLAY_REASON_LENGTH = 500;
  public static final String REQUEST_ID_HEADER = "X-Request-ID";
  public static final String ACTION_REPLAY = "REPLAY";
  public static final String TRANSPORT_PUBLISH_FAILURE = "Notification transport publish failed.";
  public static final String MAX_ATTEMPTS_CONFIGURATION_FAILURE =
      "Notification outbox max-attempts must be at least one.";
  public static final String ADMIN_REQUIRED_FAILURE =
      "The platform_admin role is required for notification outbox operations.";
  public static final String INVALID_PAGE_FAILURE =
      "limit must be positive and offset must be non-negative.";
  public static final String INVALID_REPLAY_REASON_FAILURE =
      "A replay reason must contain between 10 and 500 non-whitespace characters.";
  public static final String REPLAY_QUEUED_STATUS = "queued";

  private NotificationOutboxConstants() {}
}
