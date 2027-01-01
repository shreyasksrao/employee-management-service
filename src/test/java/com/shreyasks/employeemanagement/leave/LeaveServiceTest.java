package com.shreyasks.employeemanagement.leave;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.configuration.TestBusinessTime;
import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.approval.ApprovalRepository;
import com.shreyasks.employeemanagement.approval.ApprovalRoutingService;
import com.shreyasks.employeemanagement.approval.ApprovalStatus;
import com.shreyasks.employeemanagement.notification.EmployeeNotificationContentFactory;
import com.shreyasks.employeemanagement.notification.NotificationService;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LeaveServiceTest {

  @Test
  void normalizesLeaveTypeAndDateRange() {
    UUID employeeId = UUID.randomUUID();
    LeaveService service =
        new LeaveService(
            new StubLeaveRepository(), new ExistingEmployeeRepository(), configuredConfiguration(),
            new StubApprovalRoutingService(), new StubApprovalRepository(), notifications());

    Leave leave =
        service.create(
            employeeId,
            employeeId,
            new LeaveRequest("2026-07-14", "2026-07-15", " ANNUAL ", " Family function "));

    assertThat(leave.getLeaveType()).isEqualTo("annual");
    assertThat(leave.getStartDate()).isBeforeOrEqualTo(leave.getEndDate());
    assertThat(leave.getReason()).isEqualTo("Family function");
    assertThat(leave.getApprovalStatus()).isEqualTo(ApprovalStatus.PENDING);
    assertThat(leave.getSubmittedByEmployeeId()).isEqualTo(employeeId);
    assertThat(leave.getApproverEmployeeId()).isNotEqualTo(employeeId);
  }

  @Test
  void rejectsAnEndDateBeforeTheStartDate() {
    LeaveService service =
        new LeaveService(
            new StubLeaveRepository(), new ExistingEmployeeRepository(), configuredConfiguration(),
            new StubApprovalRoutingService(), new StubApprovalRepository(), notifications());

    assertThatThrownBy(
            () ->
                service.create(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    new LeaveRequest("2026-07-15", "2026-07-14", "annual", "Family function")))
        .hasMessage("endDate must be on or after startDate.");
  }

  private static PlatformConfiguration configuredConfiguration() {
    PlatformConfiguration configuration = new PlatformConfiguration();
    PlatformConfiguration.Option type = new PlatformConfiguration.Option();
    type.setValue("annual");
    configuration.getLeave().setTypes(java.util.List.of(type));
    return configuration;
  }

  private static final class StubLeaveRepository extends LeaveRepository {

    private StubLeaveRepository() {
      super(null);
    }

    @Override
    public Leave create(UUID employeeId, Leave value) {
      value.setEmployeeId(employeeId);
      return value;
    }
  }

  private static final class ExistingEmployeeRepository extends EmployeeRepository {

    private ExistingEmployeeRepository() {
      super(null, null, TestBusinessTime.india());
    }

    @Override
    public boolean exists(UUID id) {
      return true;
    }
  }

  private static NotificationService notifications() {
    return new NotificationService(null, null, new EmployeeNotificationContentFactory()) {
      @Override
      public void notify(
          UUID recipientEmployeeId, String type, String resourceType, UUID resourceId) {}
    };
  }

  private static final class StubApprovalRoutingService extends ApprovalRoutingService {
    private StubApprovalRoutingService() { super(new ExistingEmployeeRepository()); }

    @Override
    public UUID approverFor(UUID employeeId, UUID submitterEmployeeId) {
      return UUID.randomUUID();
    }
  }

  private static final class StubApprovalRepository extends ApprovalRepository {
    private StubApprovalRepository() { super(null); }

    @Override
    public void appendHistory(String resourceType, UUID resourceId, UUID employeeId, UUID actorEmployeeId,
        com.shreyasks.employeemanagement.approval.ApprovalStatus from,
        com.shreyasks.employeemanagement.approval.ApprovalStatus to, String comment) {}
  }
}
