package com.shreyasks.employeemanagement.leave;

import com.shreyasks.employeemanagement.approval.ApprovalRepository;
import com.shreyasks.employeemanagement.approval.ApprovalRoutingService;
import com.shreyasks.employeemanagement.approval.ApprovalStatus;
import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.notification.NotificationService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class LeaveService {

  private final LeaveRepository repository;

  private final EmployeeRepository employeeRepository;

  private final PlatformConfiguration configuration;

  private final ApprovalRoutingService approvalRouting;

  private final ApprovalRepository approvalRepository;

  private final NotificationService notifications;

  @Transactional
  public Leave create(UUID employeeId, UUID actorEmployeeId, LeaveRequest request) {
    ensureEmployee(employeeId);
    Leave leave = normalize(request);
    UUID approverId = approvalRouting.approverFor(employeeId, actorEmployeeId);
    leave.setApprovalStatus(ApprovalStatus.PENDING);
    leave.setSubmittedByEmployeeId(actorEmployeeId);
    leave.setApproverEmployeeId(approverId);
    Leave created = repository.create(employeeId, leave);
    approvalRepository.appendHistory(
        "LEAVE", created.getId(), employeeId, actorEmployeeId, null, ApprovalStatus.PENDING, "Request submitted.");
    notifications.notify(approverId, "APPROVAL_REQUESTED", "LEAVE", created.getId());
    notifications.notify(employeeId, "APPROVAL_SUBMITTED", "LEAVE", created.getId());
    if (!actorEmployeeId.equals(employeeId)) {
      notifications.notify(
          actorEmployeeId, "APPROVAL_SUBMITTED_BY_ACTOR", "LEAVE", created.getId());
    }
    log.info(
        "leave_submitted leaveId={} employeeId={} approverEmployeeId={} startDate={} endDate={} type={}",
        created.getId(),
        employeeId,
        approverId,
        created.getStartDate(),
        created.getEndDate(),
        created.getLeaveType());
    return created;
  }

  public List<Leave> list(UUID employeeId, LocalDate from, LocalDate to) {
    ensureEmployee(employeeId);
    if (from != null && to != null && to.isBefore(from)) {
      throw DomainErrors.invalidQuery("to must be on or after from.");
    }
    List<Leave> leaves = repository.list(employeeId, from, to);
    log.debug(
        "leave_list_completed employeeId={} returned={} from={} to={}",
        employeeId,
        leaves.size(),
        from,
        to);
    return leaves;
  }

  @Transactional
  public Leave update(UUID id, UUID actorEmployeeId, LeaveRequest request) {
    Leave previous = repository.find(id);
    Leave leave = normalize(request);
    UUID approverId = approvalRouting.approverFor(previous.getEmployeeId(), actorEmployeeId);
    leave.setApproverEmployeeId(approverId);
    Leave updated = repository.update(id, leave, actorEmployeeId);
    approvalRepository.appendHistory(
        "LEAVE",
        id,
        updated.getEmployeeId(),
        actorEmployeeId,
        previous.getApprovalStatus(),
        ApprovalStatus.PENDING,
        "Request updated and resubmitted.");
    if (previous.getApprovalStatus() == ApprovalStatus.PENDING
        && previous.getApproverEmployeeId() != null
        && !previous.getApproverEmployeeId().equals(approverId)) {
      notifications.notify(previous.getApproverEmployeeId(), "APPROVAL_UPDATED", "LEAVE", id);
    }
    if (previous.getSubmittedByEmployeeId() != null
        && !previous.getSubmittedByEmployeeId().equals(actorEmployeeId)
        && !previous.getSubmittedByEmployeeId().equals(updated.getEmployeeId())
        && !previous.getSubmittedByEmployeeId().equals(approverId)) {
      notifications.notify(previous.getSubmittedByEmployeeId(), "APPROVAL_UPDATED", "LEAVE", id);
    }
    notifications.notify(approverId, "APPROVAL_REQUESTED", "LEAVE", id);
    notifications.notify(updated.getEmployeeId(), "APPROVAL_SUBMITTED", "LEAVE", id);
    if (!actorEmployeeId.equals(updated.getEmployeeId())) {
      notifications.notify(actorEmployeeId, "APPROVAL_SUBMITTED_BY_ACTOR", "LEAVE", id);
    }
    log.info(
        "leave_resubmitted leaveId={} employeeId={} approverEmployeeId={}",
        id,
        updated.getEmployeeId(),
        approverId);
    return updated;
  }

  @Transactional
  public void delete(UUID id, UUID actorEmployeeId) {
    Leave previous = repository.find(id);
    Leave cancelled = repository.cancel(id, actorEmployeeId);
    approvalRepository.appendHistory(
        "LEAVE",
        id,
        cancelled.getEmployeeId(),
        actorEmployeeId,
        previous.getApprovalStatus(),
        ApprovalStatus.CANCELLED,
        "Request cancelled.");
    notifications.notify(cancelled.getEmployeeId(), "APPROVAL_CANCELLED", "LEAVE", id);
    if (previous.getApproverEmployeeId() != null) {
      notifications.notify(previous.getApproverEmployeeId(), "APPROVAL_CANCELLED", "LEAVE", id);
    }
    if (!actorEmployeeId.equals(cancelled.getEmployeeId())
        && !actorEmployeeId.equals(previous.getApproverEmployeeId())) {
      notifications.notify(actorEmployeeId, "APPROVAL_CANCELLED", "LEAVE", id);
    }
    if (previous.getSubmittedByEmployeeId() != null
        && !previous.getSubmittedByEmployeeId().equals(actorEmployeeId)
        && !previous.getSubmittedByEmployeeId().equals(cancelled.getEmployeeId())
        && !previous.getSubmittedByEmployeeId().equals(previous.getApproverEmployeeId())) {
      notifications.notify(previous.getSubmittedByEmployeeId(), "APPROVAL_CANCELLED", "LEAVE", id);
    }
    log.info("leave_cancelled leaveId={} employeeId={}", id, cancelled.getEmployeeId());
  }

  public LocalDate date(String value) {
    try {
      return LocalDate.parse(value.trim());
    } catch (DateTimeParseException | NullPointerException error) {
      throw DomainErrors.invalidQuery("Date values must use YYYY-MM-DD format.");
    }
  }

  private Leave normalize(LeaveRequest request) {
    LocalDate startDate = date(request.startDate());
    LocalDate endDate = date(request.endDate());
    if (endDate.isBefore(startDate)) {
      throw DomainErrors.validation("endDate must be on or after startDate.");
    }
    String leaveType = request.leaveType().trim().toLowerCase(Locale.ROOT);
    String reason = request.reason().trim();
    if (leaveType.isBlank()) {
      throw DomainErrors.validation("leaveType is required.");
    }
    boolean leaveTypeConfigured =
        configuration.getLeave().getTypes().isEmpty()
            || configuration.getLeave().getTypes().stream()
                .map(PlatformConfiguration.Option::getValue)
                .filter(value -> value != null)
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet())
                .contains(leaveType);
    if (!leaveTypeConfigured) {
      throw DomainErrors.validation("leaveType is not configured: " + leaveType);
    }
    if (reason.isBlank()) {
      throw DomainErrors.validation("reason is required.");
    }
    Leave leave = new Leave();
    leave.setStartDate(startDate);
    leave.setEndDate(endDate);
    leave.setLeaveType(leaveType);
    leave.setReason(reason);
    return leave;
  }

  private void ensureEmployee(UUID id) {
    if (!employeeRepository.exists(id)) {
      throw DomainErrors.employeeNotFound();
    }
  }
}
