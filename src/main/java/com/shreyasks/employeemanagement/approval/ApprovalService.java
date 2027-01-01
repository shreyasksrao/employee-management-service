package com.shreyasks.employeemanagement.approval;

import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.expense.ExpenseRepository;
import com.shreyasks.employeemanagement.leave.LeaveRepository;
import com.shreyasks.employeemanagement.notification.NotificationService;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApprovalService {

  private final ApprovalRepository repository;

  private final LeaveRepository leaveRepository;

  private final ExpenseRepository expenseRepository;

  private final NotificationService notifications;

  public List<ApprovalItem> pendingFor(UUID approverEmployeeId) {
    return repository.pendingFor(approverEmployeeId);
  }

  @Transactional
  public ApprovalDecisionResult decide(
      String resourceType, UUID id, UUID approverEmployeeId, ApprovalDecisionRequest request) {
    String normalizedType = normalizeType(resourceType);
    ApprovalContext context = repository.find(normalizedType, id);
    if (context.status() != ApprovalStatus.PENDING) {
      throw DomainErrors.of(ApiErrorCode.APPROVAL_CONFLICT);
    }
    if (!approverEmployeeId.equals(context.approverEmployeeId())
        || approverEmployeeId.equals(context.submittedByEmployeeId())) {
      throw DomainErrors.of(ApiErrorCode.FORBIDDEN);
    }

    String comment = request.comment() == null ? "" : request.comment().trim();
    if (request.decision() == ApprovalDecision.REJECT && comment.isBlank()) {
      throw DomainErrors.validation("A comment is required when rejecting a request.");
    }
    ApprovalStatus next =
        request.decision() == ApprovalDecision.APPROVE
            ? ApprovalStatus.APPROVED
            : ApprovalStatus.REJECTED;
    if (normalizedType.equals("LEAVE")) {
      leaveRepository.decide(id, approverEmployeeId, next, comment);
    } else {
      expenseRepository.decide(id, approverEmployeeId, next, comment);
    }
    repository.appendHistory(
        normalizedType, id, context.employeeId(), approverEmployeeId, context.status(), next, comment);

    String notificationType =
        next == ApprovalStatus.APPROVED ? "APPROVAL_APPROVED" : "APPROVAL_REJECTED";
    notifications.notify(
        context.employeeId(), notificationType, normalizedType, id);
    if (context.submittedByEmployeeId() != null
        && !context.submittedByEmployeeId().equals(context.employeeId())
        && !context.submittedByEmployeeId().equals(approverEmployeeId)) {
      notifications.notify(
          context.submittedByEmployeeId(),
          next == ApprovalStatus.APPROVED
              ? "APPROVAL_SUBMISSION_APPROVED"
              : "APPROVAL_SUBMISSION_REJECTED",
          normalizedType,
          id);
    }
    log.info(
        "approval_decided resourceType={} resourceId={} employeeId={} decision={} approverEmployeeId={}",
        normalizedType,
        id,
        context.employeeId(),
        next,
        approverEmployeeId);
    return new ApprovalDecisionResult(normalizedType, id, next);
  }

  private String normalizeType(String value) {
    if (value == null) throw DomainErrors.invalidQuery("resourceType must be leave or expense.");
    return switch (value.trim().toUpperCase(Locale.ROOT)) {
      case "LEAVE", "LEAVES" -> "LEAVE";
      case "EXPENSE", "EXPENSES" -> "EXPENSE";
      default -> throw DomainErrors.invalidQuery("resourceType must be leave or expense.");
    };
  }
}
