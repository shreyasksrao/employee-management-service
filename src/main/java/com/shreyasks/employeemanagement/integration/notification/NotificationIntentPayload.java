package com.shreyasks.employeemanagement.integration.notification;

import java.util.List;
import java.util.UUID;

public record NotificationIntentPayload(
    String recipientId,
    String notificationType,
    String title,
    String message,
    String resourceType,
    String resourceId,
    List<String> channels) {}
