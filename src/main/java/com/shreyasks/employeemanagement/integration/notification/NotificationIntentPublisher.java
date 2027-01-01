package com.shreyasks.employeemanagement.integration.notification;

import static com.shreyasks.employeemanagement.integration.notification.NotificationIntegrationConstants.EVENT_TYPE;
import static com.shreyasks.employeemanagement.integration.notification.NotificationIntegrationConstants.IN_APP_CHANNEL;
import static com.shreyasks.employeemanagement.integration.notification.NotificationIntegrationConstants.SCHEMA_VERSION;

import com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationIntentPublisher {

  private final NotificationOutboxRepository outbox;
  private final ObjectMapper objectMapper;

  public void publish(
      String recipientId,
      String notificationType,
      String title,
      String message,
      String resourceType,
      UUID resourceId) {
    UUID eventId = UUID.randomUUID();
    NotificationIntentEvent event =
        new NotificationIntentEvent(
            eventId,
            EVENT_TYPE,
            SCHEMA_VERSION,
            Instant.now(),
            new NotificationIntentPayload(
                recipientId,
                notificationType,
                title,
                message,
                resourceType,
                resourceId == null ? null : resourceId.toString(),
                List.of(IN_APP_CHANNEL)));
    try {
      outbox.enqueue(recipientId, objectMapper.writeValueAsString(event));
      log.debug(
          "notification_intent_enqueued eventId={} recipientId={} type={}",
          eventId,
          recipientId,
          notificationType);
    } catch (JacksonException error) {
      throw new IllegalStateException("Could not serialize notification event.", error);
    }
  }
}
