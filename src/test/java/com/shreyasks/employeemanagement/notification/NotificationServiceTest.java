package com.shreyasks.employeemanagement.notification;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.shreyasks.employeemanagement.employee.Employee;
import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.integration.notification.NotificationIntentPublisher;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationServiceTest {

  private final EmployeeRepository employees = mock(EmployeeRepository.class);
  private final NotificationIntentPublisher publisher = mock(NotificationIntentPublisher.class);
  private final NotificationService service =
      new NotificationService(employees, publisher, new EmployeeNotificationContentFactory());

  @Test
  void resolvesTheOpaqueIdentitySubjectBeforeEnqueuingNotificationIntent() {
    UUID employeeId = UUID.randomUUID();
    Employee employee = new Employee();
    employee.setIdentityUserId("identity-subject-42");
    org.mockito.Mockito.when(employees.find(employeeId)).thenReturn(employee);

    service.notify(employeeId, "APPROVAL_REQUESTED", "LEAVE", UUID.randomUUID());

    verify(publisher)
        .publish(
            org.mockito.ArgumentMatchers.eq("identity-subject-42"),
            org.mockito.ArgumentMatchers.eq("APPROVAL_REQUESTED"),
            org.mockito.ArgumentMatchers.eq("Leave request needs your review"),
            org.mockito.ArgumentMatchers.eq("A leave request is waiting for your review."),
            org.mockito.ArgumentMatchers.eq("LEAVE"),
            org.mockito.ArgumentMatchers.any());
  }

  @Test
  void doesNotPublishToAnEmployeeWithoutLinkedIdentity() {
    UUID employeeId = UUID.randomUUID();
    org.mockito.Mockito.when(employees.find(employeeId)).thenReturn(new Employee());

    service.notify(employeeId, "APPROVAL_REQUESTED", "LEAVE", UUID.randomUUID());

    verify(publisher, never()).publish(
        org.mockito.ArgumentMatchers.anyString(),
        org.mockito.ArgumentMatchers.anyString(),
        org.mockito.ArgumentMatchers.anyString(),
        org.mockito.ArgumentMatchers.anyString(),
        org.mockito.ArgumentMatchers.anyString(),
        org.mockito.ArgumentMatchers.any());
  }
}
