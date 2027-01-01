package com.shreyasks.employeemanagement.integration.outbox;

import static com.shreyasks.employeemanagement.http.EmployeeAccess.SUBJECT_ATTRIBUTE;
import static com.shreyasks.employeemanagement.http.InternalApiKeyFilter.ADMIN_ATTRIBUTE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class NotificationOutboxAdminControllerTest {

  @Test
  void replaysDeadLetterWithAuditableActorAndReason() {
    NotificationOutboxRepository repository = org.mockito.Mockito.mock(NotificationOutboxRepository.class);
    NotificationOutboxAdminController controller = new NotificationOutboxAdminController(repository);
    UUID id = UUID.randomUUID();
    MockHttpServletRequest request = adminRequest();
    request.addHeader("X-Request-ID", "request-123");
    when(repository.replayDeadLetter(id, "admin-subject", "Corrected downstream routing", "request-123"))
        .thenReturn(true);

    var response =
        controller.replay(
            id,
            new NotificationOutboxReplayRequest("Corrected downstream routing"),
            request);

    assertThat(response.getStatusCode().value()).isEqualTo(202);
    assertThat(response.getBody().getOutboxId()).isEqualTo(id);
    verify(repository)
        .replayDeadLetter(id, "admin-subject", "Corrected downstream routing", "request-123");
  }

  @Test
  void refusesReplayWhenMessageIsNoLongerDeadLettered() {
    NotificationOutboxRepository repository = org.mockito.Mockito.mock(NotificationOutboxRepository.class);
    NotificationOutboxAdminController controller = new NotificationOutboxAdminController(repository);
    UUID id = UUID.randomUUID();
    when(repository.replayDeadLetter(id, "admin-subject", "Corrected downstream routing", null))
        .thenReturn(false);

    assertThatThrownBy(
            () ->
                controller.replay(
                    id,
                    new NotificationOutboxReplayRequest("Corrected downstream routing"),
                    adminRequest()))
        .isInstanceOfSatisfying(
            com.shreyasks.employeemanagement.exception.ApiException.class,
            error -> assertThat(error.getCode()).isEqualTo(ApiErrorCode.NOTIFICATION_OUTBOX_NOT_REPLAYABLE.code()));
  }

  @Test
  void deadLetterListingIsNoStoreAndPaginated() {
    NotificationOutboxRepository repository = org.mockito.Mockito.mock(NotificationOutboxRepository.class);
    NotificationOutboxAdminController controller = new NotificationOutboxAdminController(repository);
    when(repository.listDeadLetters(25, 5)).thenReturn(List.of());
    when(repository.countDeadLetters()).thenReturn(5L);

    var response = controller.deadLetters(adminRequest(), 5, 25);

    assertThat(response.getBody().getTotal()).isEqualTo(5);
    assertThat(response.getBody().getLimit()).isEqualTo(25);
    assertThat(response.getHeaders().getCacheControl()).contains("no-store");
    verify(repository).listDeadLetters(25, 5);
  }

  @Test
  void returnsReplayAuditForAnAdmin() {
    NotificationOutboxRepository repository = org.mockito.Mockito.mock(NotificationOutboxRepository.class);
    NotificationOutboxAdminController controller = new NotificationOutboxAdminController(repository);
    UUID id = UUID.randomUUID();
    when(repository.listReplayAudit(id, 50, 0)).thenReturn(List.of());
    when(repository.countReplayAudit(id)).thenReturn(0L);

    var response = controller.replayAudit(id, adminRequest(), 0, 50);

    assertThat(response.getStatusCode().value()).isEqualTo(200);
    assertThat(response.getBody().getTotal()).isZero();
    verify(repository).listReplayAudit(id, 50, 0);
  }

  @Test
  void rejectsReplayReasonThatBecomesTooShortAfterTrimming() {
    NotificationOutboxRepository repository = org.mockito.Mockito.mock(NotificationOutboxRepository.class);
    NotificationOutboxAdminController controller = new NotificationOutboxAdminController(repository);

    assertThatThrownBy(
            () ->
                controller.replay(
                    UUID.randomUUID(),
                    new NotificationOutboxReplayRequest("      too short    "),
                    adminRequest()))
        .isInstanceOf(com.shreyasks.employeemanagement.exception.ApiException.class)
        .hasMessageContaining("between 10 and 500");
  }

  private MockHttpServletRequest adminRequest() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(ADMIN_ATTRIBUTE, true);
    request.setAttribute(SUBJECT_ATTRIBUTE, "admin-subject");
    return request;
  }
}
