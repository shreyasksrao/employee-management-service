package com.shreyasks.employeemanagement.expense;

import com.shreyasks.employeemanagement.approval.ApprovalRepository;
import com.shreyasks.employeemanagement.approval.ApprovalRoutingService;
import com.shreyasks.employeemanagement.approval.ApprovalStatus;
import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.notification.NotificationService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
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
public class ExpenseService {

  private final ExpenseRepository repository;

  private final EmployeeRepository employeeRepository;

  private final PlatformConfiguration configuration;

  private final ApprovalRoutingService approvalRouting;

  private final ApprovalRepository approvalRepository;

  private final NotificationService notifications;

  @Transactional
  public Expense create(UUID employeeId, UUID actorEmployeeId, ExpenseRequest request) {
    ensureEmployee(employeeId);
    Expense value = normalize(request);
    UUID approverId = approvalRouting.approverFor(employeeId, actorEmployeeId);
    value.setApprovalStatus(ApprovalStatus.PENDING);
    value.setSubmittedByEmployeeId(actorEmployeeId);
    value.setApproverEmployeeId(approverId);
    Expense created = repository.create(employeeId, value);
    approvalRepository.appendHistory(
        "EXPENSE", created.getId(), employeeId, actorEmployeeId, null, ApprovalStatus.PENDING, "Request submitted.");
    notifications.notify(approverId, "APPROVAL_REQUESTED", "EXPENSE", created.getId());
    notifications.notify(employeeId, "APPROVAL_SUBMITTED", "EXPENSE", created.getId());
    if (!actorEmployeeId.equals(employeeId)) {
      notifications.notify(
          actorEmployeeId, "APPROVAL_SUBMITTED_BY_ACTOR", "EXPENSE", created.getId());
    }
    log.info(
        "expense_submitted expenseId={} employeeId={} approverEmployeeId={}",
        created.getId(),
        employeeId,
        approverId);
    return created;
  }

  public ExpensePage list(
      UUID employeeId,
      String tag,
      String currency,
      LocalDate from,
      LocalDate to,
      int limit,
      int offset) {
    int effective =
        limit <= 0 || limit > configuration.getPagination().getMaxPageSize()
            ? configuration.getPagination().getDefaultPageSize()
            : limit;
    ExpensePage page = repository.list(
        employeeId, normalizeTag(tag), normalizeCurrency(currency), from, to, effective, offset);
    log.debug(
        "expense_list_completed employeeId={} returned={} total={} limit={} offset={}",
        employeeId,
        page.expenses().size(),
        page.pagination().total(),
        effective,
        offset);
    return page;
  }

  @Transactional
  public Expense update(UUID id, UUID actorEmployeeId, ExpenseRequest request) {
    Expense previous = repository.find(id);
    Expense value = normalize(request);
    UUID approverId = approvalRouting.approverFor(previous.getEmployeeId(), actorEmployeeId);
    value.setApproverEmployeeId(approverId);
    Expense updated = repository.update(id, value, actorEmployeeId);
    approvalRepository.appendHistory(
        "EXPENSE",
        id,
        updated.getEmployeeId(),
        actorEmployeeId,
        previous.getApprovalStatus(),
        ApprovalStatus.PENDING,
        "Request updated and resubmitted.");
    if (previous.getApprovalStatus() == ApprovalStatus.PENDING
        && previous.getApproverEmployeeId() != null
        && !previous.getApproverEmployeeId().equals(approverId)) {
      notifications.notify(previous.getApproverEmployeeId(), "APPROVAL_UPDATED", "EXPENSE", id);
    }
    if (previous.getSubmittedByEmployeeId() != null
        && !previous.getSubmittedByEmployeeId().equals(actorEmployeeId)
        && !previous.getSubmittedByEmployeeId().equals(updated.getEmployeeId())
        && !previous.getSubmittedByEmployeeId().equals(approverId)) {
      notifications.notify(previous.getSubmittedByEmployeeId(), "APPROVAL_UPDATED", "EXPENSE", id);
    }
    notifications.notify(approverId, "APPROVAL_REQUESTED", "EXPENSE", id);
    notifications.notify(updated.getEmployeeId(), "APPROVAL_SUBMITTED", "EXPENSE", id);
    if (!actorEmployeeId.equals(updated.getEmployeeId())) {
      notifications.notify(actorEmployeeId, "APPROVAL_SUBMITTED_BY_ACTOR", "EXPENSE", id);
    }
    log.info(
        "expense_resubmitted expenseId={} employeeId={} approverEmployeeId={}",
        id,
        updated.getEmployeeId(),
        approverId);
    return updated;
  }

  @Transactional
  public void delete(UUID id, UUID actorEmployeeId) {
    Expense previous = repository.find(id);
    Expense cancelled = repository.cancel(id, actorEmployeeId);
    approvalRepository.appendHistory(
        "EXPENSE",
        id,
        cancelled.getEmployeeId(),
        actorEmployeeId,
        previous.getApprovalStatus(),
        ApprovalStatus.CANCELLED,
        "Request cancelled.");
    notifications.notify(cancelled.getEmployeeId(), "APPROVAL_CANCELLED", "EXPENSE", id);
    if (previous.getApproverEmployeeId() != null) {
      notifications.notify(previous.getApproverEmployeeId(), "APPROVAL_CANCELLED", "EXPENSE", id);
    }
    if (!actorEmployeeId.equals(cancelled.getEmployeeId())
        && !actorEmployeeId.equals(previous.getApproverEmployeeId())) {
      notifications.notify(actorEmployeeId, "APPROVAL_CANCELLED", "EXPENSE", id);
    }
    if (previous.getSubmittedByEmployeeId() != null
        && !previous.getSubmittedByEmployeeId().equals(actorEmployeeId)
        && !previous.getSubmittedByEmployeeId().equals(cancelled.getEmployeeId())
        && !previous.getSubmittedByEmployeeId().equals(previous.getApproverEmployeeId())) {
      notifications.notify(previous.getSubmittedByEmployeeId(), "APPROVAL_CANCELLED", "EXPENSE", id);
    }
    log.info("expense_cancelled expenseId={} employeeId={}", id, cancelled.getEmployeeId());
  }

  public ExpenseSummary summary(
      UUID employeeId, String tag, String currency, LocalDate from, LocalDate to) {
    if (from == null || to == null) {
      throw DomainErrors.invalidQuery("from and to are required for an expense summary.");
    }
    if (!to.isAfter(from)) {
      throw DomainErrors.invalidQuery("to must be after from");
    }
    String normalizedCurrency = normalizeCurrency(currency);
    if (normalizedCurrency.isBlank()) {
      throw DomainErrors.invalidQuery("currency is required for an expense summary.");
    }
    ExpenseSummary summary =
        repository.summary(employeeId, normalizeTag(tag), normalizedCurrency, from, to);
    log.debug(
        "expense_summary_completed employeeId={} entries={} tags={} from={} to={}",
        employeeId,
        summary.entryCount(),
        summary.tagCount(),
        from,
        to);
    return summary;
  }

  public LocalDate date(String value) {
    try {
      return LocalDate.parse(value.trim());
    } catch (DateTimeParseException | NullPointerException error) {
      throw DomainErrors.invalidQuery("Date values must use YYYY-MM-DD format.");
    }
  }

  private Expense normalize(ExpenseRequest request) {
    if (request.amount() == null || request.amount().signum() <= 0) {
      throw DomainErrors.validation("amount must be greater than zero");
    }
    String description = request.description().trim();
    String tag = normalizeTag(request.expenseTag());
    if (description.isBlank()) {
      throw DomainErrors.validation("description is required");
    }
    if (tag.isBlank()) {
      throw DomainErrors.validation("expenseTag is required");
    }
    String currency = request.currency().trim().toUpperCase(Locale.ROOT);
    boolean currencyConfigured =
        configuration.getExpense().getCurrencies().isEmpty()
            || configuration.getExpense().getCurrencies().stream()
                .map(PlatformConfiguration.Option::getValue)
                .filter(value -> value != null)
                .map(value -> value.toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet())
                .contains(currency);
    if (!currencyConfigured) {
      throw DomainErrors.validation("currency is not configured: " + currency);
    }
    boolean expenseTagConfigured =
        configuration.getExpense().getTags().isEmpty()
            || configuration.getExpense().getTags().stream()
                .map(PlatformConfiguration.Option::getValue)
                .filter(value -> value != null)
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet())
                .contains(tag);
    if (!expenseTagConfigured) {
      throw DomainErrors.validation("expenseTag is not configured: " + tag);
    }
    Expense expense = new Expense();
    expense.setExpenseDate(request.expenseDate());
    expense.setAmount(request.amount());
    expense.setCurrency(currency);
    expense.setDescription(description);
    expense.setExpenseTag(tag);
    return expense;
  }

  private String normalizeTag(String tag) {
    return tag == null ? "" : tag.trim().toLowerCase(Locale.ROOT);
  }

  private String normalizeCurrency(String currency) {
    if (currency == null || currency.isBlank()) return "";
    String normalized = currency.trim().toUpperCase(Locale.ROOT);
    boolean configured =
        configuration.getExpense().getCurrencies().isEmpty()
            || configuration.getExpense().getCurrencies().stream()
                .map(PlatformConfiguration.Option::getValue)
                .filter(value -> value != null)
                .map(value -> value.toUpperCase(Locale.ROOT))
                .anyMatch(normalized::equals);
    if (!normalized.matches("[A-Z]{3}") || !configured) {
      throw DomainErrors.invalidQuery("currency must be a configured three-letter code.");
    }
    return normalized;
  }

  private void ensureEmployee(UUID id) {
    if (!employeeRepository.exists(id)) {
      throw DomainErrors.employeeNotFound();
    }
  }
}
