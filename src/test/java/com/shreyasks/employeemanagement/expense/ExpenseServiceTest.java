package com.shreyasks.employeemanagement.expense;

import static org.assertj.core.api.Assertions.assertThat;

import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.configuration.TestBusinessTime;
import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.approval.ApprovalRepository;
import com.shreyasks.employeemanagement.approval.ApprovalRoutingService;
import com.shreyasks.employeemanagement.approval.ApprovalStatus;
import com.shreyasks.employeemanagement.notification.NotificationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ExpenseServiceTest {

  @Test
  void normalizesCurrencyAndTag() {
    UUID employeeId = UUID.randomUUID();
    ExpenseService service =
        new ExpenseService(
            new StubExpenseRepository(),
            new ExistingEmployeeRepository(),
            configuredConfiguration(),
            new StubApprovalRoutingService(),
            new StubApprovalRepository(),
            new NotificationService(null, null, new com.shreyasks.employeemanagement.notification.EmployeeNotificationContentFactory()) {
              @Override
              public void notify(
                  UUID recipientEmployeeId, String type, String resourceType, UUID resourceId) {}
            });
    Expense expense =
        service.create(
            employeeId,
            employeeId,
            new ExpenseRequest(
                LocalDate.of(2026, 1, 1), new BigDecimal("12.50"), "inr", " Lunch ", " Meals "));
    assertThat(expense.getCurrency()).isEqualTo("INR");
    assertThat(expense.getExpenseTag()).isEqualTo("meals");
    assertThat(expense.getApprovalStatus()).isEqualTo(ApprovalStatus.PENDING);
    assertThat(expense.getSubmittedByEmployeeId()).isEqualTo(employeeId);
    assertThat(expense.getApproverEmployeeId()).isNotEqualTo(employeeId);
  }

  private static PlatformConfiguration configuredConfiguration() {
    PlatformConfiguration configuration = new PlatformConfiguration();
    configuration.getPagination().setDefaultPageSize(50);
    configuration.getPagination().setMaxPageSize(100);
    PlatformConfiguration.Option currency = new PlatformConfiguration.Option();
    currency.setValue("INR");
    configuration.getExpense().setCurrencies(java.util.List.of(currency));
    return configuration;
  }

  private static final class StubExpenseRepository extends ExpenseRepository {
    private StubExpenseRepository() {
      super(null);
    }

    @Override
    public Expense create(UUID employeeId, Expense value) {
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
