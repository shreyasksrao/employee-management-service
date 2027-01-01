package com.shreyasks.employeemanagement.integration.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class NotificationIntentPublisherTest {

  @Test
  void writesVersionedDisplayReadyEventToTheTransactionalOutbox() throws Exception {
    NotificationOutboxRepository outbox = mock(NotificationOutboxRepository.class);
    ObjectMapper mapper = mock(ObjectMapper.class);
    ArgumentCaptor<Object> eventCapture = ArgumentCaptor.forClass(Object.class);
    when(mapper.writeValueAsString(eventCapture.capture())).thenReturn("event-json");
    NotificationIntentPublisher publisher = new NotificationIntentPublisher(outbox, mapper);
    UUID resourceId = UUID.randomUUID();

    publisher.publish(
        "opaque-subject",
        "com.example.leave.review-needed",
        "Leave request needs your review",
        "A leave request is waiting for your review.",
        "leave",
        resourceId);

    verify(outbox).enqueue("opaque-subject", "event-json");
    NotificationIntentEvent event = (NotificationIntentEvent) eventCapture.getValue();
    assertThat(event.eventType()).isEqualTo("notification.requested");
    assertThat(event.schemaVersion()).isEqualTo(2);
    assertThat(event.payload().recipientId()).isEqualTo("opaque-subject");
    assertThat(event.payload().notificationType()).isEqualTo("com.example.leave.review-needed");
    assertThat(event.payload().title()).isEqualTo("Leave request needs your review");
    assertThat(event.payload().message()).isEqualTo("A leave request is waiting for your review.");
    assertThat(event.payload().resourceType()).isEqualTo("leave");
    assertThat(event.payload().resourceId()).isEqualTo(resourceId.toString());
    assertThat(event.payload().channels()).containsExactly("IN_APP");
  }
}
