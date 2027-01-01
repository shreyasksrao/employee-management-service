package com.shreyasks.employeemanagement.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.http.EmployeeAccess;
import com.shreyasks.employeemanagement.notification.NotificationService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FeedbackServiceTest {

  private static final UUID MANAGER_ID = UUID.randomUUID();
  private static final UUID EMPLOYEE_ID = UUID.randomUUID();
  private static final UUID REVIEWER_ID = UUID.randomUUID();
  private static final UUID REQUEST_ID = UUID.randomUUID();

  private final FeedbackRepository repository = mock(FeedbackRepository.class);
  private final EmployeeAccess employeeAccess = mock(EmployeeAccess.class);
  private final EmployeeRepository employees = mock(EmployeeRepository.class);
  private final NotificationService notifications = mock(NotificationService.class);
  private final FeedbackService service =
      new FeedbackService(repository, employeeAccess, employees, configuration(), notifications);

  @Test
  void managerCanRequestNamedFeedbackFromEligibleReviewersInTheirTree() {
    when(employeeAccess.manages(MANAGER_ID, EMPLOYEE_ID)).thenReturn(true);
    when(employeeAccess.inManagerTree(MANAGER_ID, REVIEWER_ID)).thenReturn(true);
    when(employees.isEligibleApprover(REVIEWER_ID)).thenReturn(true);
    when(repository.createRequests(
            MANAGER_ID,
            EMPLOYEE_ID,
            "recognition",
            "Project delivery",
            "Please comment on collaboration and ownership.",
            List.of(REVIEWER_ID)))
        .thenReturn(List.of(assignment("PENDING", null)));

    List<Feedback> created = service.createRequests(MANAGER_ID, true, EMPLOYEE_ID, request());

    assertThat(created).hasSize(1);
    verify(notifications)
        .notify(REVIEWER_ID, "FEEDBACK_REQUESTED", "FEEDBACK", REQUEST_ID);
  }

  @Test
  void nonManagerCannotInitiateFeedbackRequests() {
    assertThatThrownBy(() -> service.createRequests(MANAGER_ID, false, EMPLOYEE_ID, request()))
        .hasMessage("You are not authorized to perform this operation.");

    verify(repository, never())
        .createRequests(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyList());
  }

  @Test
  void managerCannotRequestFeedbackForAnEmployeeOutsideTheirTree() {
    when(employeeAccess.manages(MANAGER_ID, EMPLOYEE_ID)).thenReturn(false);

    assertThatThrownBy(() -> service.createRequests(MANAGER_ID, true, EMPLOYEE_ID, request()))
        .hasMessage("You are not authorized to perform this operation.");

    verify(repository, never())
        .createRequests(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyList());
  }

  @Test
  void reviewerMustBeInTheManagerTreeAndIdentityLinked() {
    when(employeeAccess.manages(MANAGER_ID, EMPLOYEE_ID)).thenReturn(true);
    when(employeeAccess.inManagerTree(MANAGER_ID, REVIEWER_ID)).thenReturn(true);
    when(employees.isEligibleApprover(REVIEWER_ID)).thenReturn(false);

    assertThatThrownBy(() -> service.createRequests(MANAGER_ID, true, EMPLOYEE_ID, request()))
        .hasMessage("Each reviewer must be active and linked to an identity account.");

    verify(repository, never())
        .createRequests(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyList());
  }

  @Test
  void onlyAssignedReviewerCanSubmitAndResponseNotifiesEmployeeAndManager() {
    when(repository.find(REQUEST_ID)).thenReturn(assignment("PENDING", null));
    when(repository.complete(REQUEST_ID, REVIEWER_ID, "Strong collaboration."))
        .thenReturn(assignment("COMPLETED", "Strong collaboration."));
    FeedbackResponseRequest response = new FeedbackResponseRequest();
    response.setMessage(" Strong collaboration. ");

    Feedback completed = service.submitResponse(REQUEST_ID, REVIEWER_ID, response);

    assertThat(completed.getStatus()).isEqualTo("COMPLETED");
    verify(repository).complete(REQUEST_ID, REVIEWER_ID, "Strong collaboration.");
    verify(notifications).notify(EMPLOYEE_ID, "FEEDBACK_RECEIVED", "FEEDBACK", REQUEST_ID);
    verify(notifications)
        .notify(MANAGER_ID, "FEEDBACK_RESPONSE_RECEIVED", "FEEDBACK", REQUEST_ID);
  }

  @Test
  void rejectsResponseFromAnEmployeeWhoWasNotAssigned() {
    when(repository.find(REQUEST_ID)).thenReturn(assignment("PENDING", null));
    FeedbackResponseRequest response = new FeedbackResponseRequest();
    response.setMessage("A useful note.");

    assertThatThrownBy(() -> service.submitResponse(REQUEST_ID, MANAGER_ID, response))
        .hasMessage("You are not authorized to perform this operation.");

    verify(repository, never()).complete(
        org.mockito.ArgumentMatchers.any(),
        org.mockito.ArgumentMatchers.any(),
        org.mockito.ArgumentMatchers.anyString());
  }

  @Test
  void rejectsASecondResponseToACompletedRequest() {
    when(repository.find(REQUEST_ID)).thenReturn(assignment("COMPLETED", "Already submitted."));
    FeedbackResponseRequest response = new FeedbackResponseRequest();
    response.setMessage("Another note.");

    assertThatThrownBy(() -> service.submitResponse(REQUEST_ID, REVIEWER_ID, response))
        .hasMessage("This feedback request has already been answered.");
  }

  private static PlatformConfiguration configuration() {
    PlatformConfiguration configuration = new PlatformConfiguration();
    PlatformConfiguration.Option category = new PlatformConfiguration.Option();
    category.setValue("recognition");
    category.setLabel("Recognition");
    configuration.getFeedback().setCategories(List.of(category));
    return configuration;
  }

  private static FeedbackRequest request() {
    FeedbackRequest request = new FeedbackRequest();
    request.setCategory(" Recognition ");
    request.setSubject(" Project delivery ");
    request.setPrompt(" Please comment on collaboration and ownership. ");
    request.setReviewerIds(List.of(REVIEWER_ID));
    return request;
  }

  private static Feedback assignment(String status, String responseMessage) {
    Feedback feedback = new Feedback();
    feedback.setId(REQUEST_ID);
    feedback.setEmployeeId(EMPLOYEE_ID);
    feedback.setManagerId(MANAGER_ID);
    feedback.setReviewerEmployeeId(REVIEWER_ID);
    feedback.setCategory("recognition");
    feedback.setSubject("Project delivery");
    feedback.setPrompt("Please comment on collaboration and ownership.");
    feedback.setStatus(status);
    feedback.setResponseMessage(responseMessage);
    feedback.setCreatedAt(Instant.parse("2026-11-10T10:00:00Z"));
    if (responseMessage != null) {
      feedback.setSubmittedAt(Instant.parse("2026-11-11T10:00:00Z"));
    }
    return feedback;
  }
}
