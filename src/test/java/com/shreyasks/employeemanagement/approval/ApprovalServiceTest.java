package com.shreyasks.employeemanagement.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shreyasks.employeemanagement.expense.ExpenseRepository;
import com.shreyasks.employeemanagement.leave.LeaveRepository;
import com.shreyasks.employeemanagement.notification.EmployeeNotificationContentFactory;
import com.shreyasks.employeemanagement.notification.NotificationService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ApprovalServiceTest {

  private static final UUID EMPLOYEE_ID = UUID.randomUUID();
  private static final UUID APPROVER_ID = UUID.randomUUID();
  private static final UUID SUBMITTER_ID = UUID.randomUUID();
  private static final UUID REQUEST_ID = UUID.randomUUID();

  @Test
  void approvesOnlyWhenCalledByTheAssignedApproverAndNotifiesOwnerAndSubmitter() {
    Fixture fixture = new Fixture(context(SUBMITTER_ID));

    ApprovalDecisionResult result =
        fixture.service.decide(
            "leaves", REQUEST_ID, APPROVER_ID, new ApprovalDecisionRequest(ApprovalDecision.APPROVE, null));

    assertThat(result.status()).isEqualTo(ApprovalStatus.APPROVED);
    assertThat(fixture.leaveRepository.decidedStatus).isEqualTo(ApprovalStatus.APPROVED);
    assertThat(fixture.notifications)
        .containsExactly(EMPLOYEE_ID, SUBMITTER_ID);
  }

  @Test
  void rejectsWithoutChangingStateWhenTheDecisionHasNoReason() {
    Fixture fixture = new Fixture(context(EMPLOYEE_ID));

    assertThatThrownBy(
            () ->
                fixture.service.decide(
                    "LEAVE", REQUEST_ID, APPROVER_ID, new ApprovalDecisionRequest(ApprovalDecision.REJECT, " ")))
        .hasMessage("A comment is required when rejecting a request.");
    assertThat(fixture.leaveRepository.decidedStatus).isNull();
    assertThat(fixture.notifications).isEmpty();
  }

  @Test
  void preventsAnyoneOtherThanTheAssignedApproverFromDeciding() {
    Fixture fixture = new Fixture(context(EMPLOYEE_ID));

    assertThatThrownBy(
            () ->
                fixture.service.decide(
                    "LEAVE",
                    REQUEST_ID,
                    UUID.randomUUID(),
                    new ApprovalDecisionRequest(ApprovalDecision.APPROVE, null)))
        .hasMessage("You are not authorized to perform this operation.");
    assertThat(fixture.leaveRepository.decidedStatus).isNull();
  }

  private static ApprovalContext context(UUID submittedBy) {
    return new ApprovalContext(
        REQUEST_ID, "LEAVE", EMPLOYEE_ID, submittedBy, APPROVER_ID, ApprovalStatus.PENDING);
  }

  private static final class Fixture {
    private final List<UUID> notifications = new ArrayList<>();
    private final StubLeaveRepository leaveRepository = new StubLeaveRepository();
    private final ApprovalService service;

    private Fixture(ApprovalContext context) {
      ApprovalRepository approvalRepository =
          new ApprovalRepository(null) {
            @Override
            public ApprovalContext find(String resourceType, UUID id) {
              return context;
            }

            @Override
            public void appendHistory(
                String resourceType,
                UUID resourceId,
                UUID employeeId,
                UUID actorEmployeeId,
                ApprovalStatus from,
                ApprovalStatus to,
                String comment) {}
          };
      NotificationService notificationService =
          new NotificationService(null, null, new EmployeeNotificationContentFactory()) {
            @Override
            public void notify(
                UUID recipientEmployeeId, String type, String resourceType, UUID resourceId) {
              notifications.add(recipientEmployeeId);
            }
          };
      service =
          new ApprovalService(
              approvalRepository,
              leaveRepository,
              new ExpenseRepository(null),
              notificationService);
    }
  }

  private static final class StubLeaveRepository extends LeaveRepository {
    private ApprovalStatus decidedStatus;

    private StubLeaveRepository() {
      super(null);
    }

    @Override
    public void decide(UUID id, UUID approverEmployeeId, ApprovalStatus status, String comment) {
      decidedStatus = status;
    }
  }
}
