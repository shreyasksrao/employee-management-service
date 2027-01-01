package com.shreyasks.employeemanagement.integration.notification;

import java.time.Instant;
import java.util.UUID;

public record NotificationIntentEvent(
    UUID eventId,
    String eventType,
    int schemaVersion,
    Instant occurredAt,
    NotificationIntentPayload payload) {}
