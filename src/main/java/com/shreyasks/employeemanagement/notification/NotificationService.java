package com.shreyasks.employeemanagement.notification;

import com.shreyasks.employeemanagement.employee.Employee;
import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.integration.notification.NotificationIntentPublisher;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

  private final EmployeeRepository employees;

  private final NotificationIntentPublisher publisher;

  private final EmployeeNotificationContentFactory contentFactory;

  @Transactional(propagation = Propagation.MANDATORY)
  public void notify(
      UUID recipientEmployeeId, String type, String resourceType, UUID resourceId) {
    enqueue(recipientEmployeeId, type, resourceType, resourceId);
  }

  private void enqueue(UUID recipientEmployeeId, String type, String resourceType, UUID resourceId) {
    if (recipientEmployeeId == null) return;
    Employee recipient = employees.find(recipientEmployeeId);
    if (recipient.getIdentityUserId() == null || recipient.getIdentityUserId().isBlank()) {
      log.debug(
          "notification_intent_skipped_unlinked_employee employeeId={} type={}",
          recipientEmployeeId,
          type);
      return;
    }
    EmployeeNotificationContent content = contentFactory.create(type, resourceType);
    publisher.publish(
        recipient.getIdentityUserId(),
        type,
        content.title(),
        content.message(),
        resourceType,
        resourceId);
    log.debug(
        "notification_created type={} recipientEmployeeId={} resourceType={} resourceId={}",
        type,
        recipientEmployeeId,
        resourceType,
        resourceId);
  }

}
