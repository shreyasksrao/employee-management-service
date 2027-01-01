package com.shreyasks.employeemanagement.feedback;

import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.http.EmployeeAccess;
import com.shreyasks.employeemanagement.notification.NotificationService;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class FeedbackService {

  private static final String RESOURCE_TYPE = "FEEDBACK";
  private static final String FEEDBACK_REQUESTED = "FEEDBACK_REQUESTED";
  private static final String FEEDBACK_RECEIVED = "FEEDBACK_RECEIVED";
  private static final String FEEDBACK_RESPONSE_RECEIVED = "FEEDBACK_RESPONSE_RECEIVED";
  private static final String PENDING = "PENDING";

  private final FeedbackRepository repository;

  private final EmployeeAccess employeeAccess;

  private final EmployeeRepository employeeRepository;

  private final PlatformConfiguration configuration;

  private final NotificationService notifications;

  @Transactional
  public List<Feedback> createRequests(
      UUID managerId,
      boolean managerRole,
      UUID employeeId,
      FeedbackRequest request) {
    if (!managerRole || !employeeAccess.manages(managerId, employeeId)) {
      throw DomainErrors.of(ApiErrorCode.FORBIDDEN);
    }

    List<UUID> reviewerIds = normalizeReviewers(employeeId, managerId, request.getReviewerIds());
    String category = normalizeCategory(request.getCategory());
    String subject = normalizeText(request.getSubject(), "subject");
    String prompt = normalizeText(request.getPrompt(), "prompt");
    List<Feedback> created =
        repository.createRequests(managerId, employeeId, category, subject, prompt, reviewerIds);

    for (Feedback assignment : created) {
      notifications.notify(
          assignment.getReviewerEmployeeId(),
          FEEDBACK_REQUESTED,
          RESOURCE_TYPE,
          assignment.getId());
    }
    log.info(
        "feedback_review_requested managerId={} employeeId={} reviewerCount={} category={}",
        managerId,
        employeeId,
        created.size(),
        category);
    return created;
  }

  public List<Feedback> receivedBy(UUID employeeId) {
    List<Feedback> feedback = repository.receivedBy(employeeId);
    log.debug("feedback_received_list employeeId={} returned={}", employeeId, feedback.size());
    return feedback;
  }

  public List<Feedback> givenBy(UUID managerId, boolean managerRole) {
    if (!managerRole) {
      throw DomainErrors.of(ApiErrorCode.FORBIDDEN);
    }
    List<Feedback> feedback = repository.givenBy(managerId);
    log.debug("feedback_requests_created_list managerId={} returned={}", managerId, feedback.size());
    return feedback;
  }

  public List<Feedback> assignedTo(UUID reviewerId) {
    List<Feedback> feedback = repository.assignedTo(reviewerId);
    log.debug("feedback_requests_assigned_list reviewerId={} returned={}", reviewerId, feedback.size());
    return feedback;
  }

  @Transactional
  public Feedback submitResponse(UUID requestId, UUID reviewerId, FeedbackResponseRequest request) {
    Feedback assignedRequest = repository.find(requestId);
    if (!reviewerId.equals(assignedRequest.getReviewerEmployeeId())) {
      throw DomainErrors.of(ApiErrorCode.FORBIDDEN);
    }
    if (!PENDING.equals(assignedRequest.getStatus())) {
      throw DomainErrors.feedbackRequestConflict();
    }

    String message = normalizeText(request.getMessage(), "message");
    Feedback completed = repository.complete(requestId, reviewerId, message);
    notifications.notify(completed.getEmployeeId(), FEEDBACK_RECEIVED, RESOURCE_TYPE, requestId);
    if (!reviewerId.equals(completed.getManagerId())) {
      notifications.notify(
          completed.getManagerId(), FEEDBACK_RESPONSE_RECEIVED, RESOURCE_TYPE, requestId);
    }
    log.info(
        "feedback_response_submitted requestId={} employeeId={} reviewerId={} managerId={}",
        requestId,
        completed.getEmployeeId(),
        reviewerId,
        completed.getManagerId());
    return completed;
  }

  private List<UUID> normalizeReviewers(UUID employeeId, UUID managerId, List<UUID> reviewerIds) {
    if (reviewerIds == null || reviewerIds.isEmpty()) {
      throw DomainErrors.validation("At least one reviewer is required.");
    }
    if (reviewerIds.size() > 100) {
      throw DomainErrors.validation("No more than 100 reviewers can be assigned at once.");
    }
    Set<UUID> distinctReviewers = new HashSet<>(reviewerIds);
    if (distinctReviewers.size() != reviewerIds.size()) {
      throw DomainErrors.validation("Reviewer ids must be unique.");
    }
    for (UUID reviewerId : reviewerIds) {
      if (reviewerId == null || reviewerId.equals(employeeId)) {
        throw DomainErrors.validation("The employee receiving feedback cannot review themselves.");
      }
      if (!employeeAccess.inManagerTree(managerId, reviewerId)) {
        throw DomainErrors.of(ApiErrorCode.FORBIDDEN);
      }
      if (!employeeRepository.isEligibleApprover(reviewerId)) {
        throw DomainErrors.validation("Each reviewer must be active and linked to an identity account.");
      }
    }
    return List.copyOf(reviewerIds);
  }

  private String normalizeCategory(String value) {
    if (value == null || value.isBlank()) {
      throw DomainErrors.validation("category is required.");
    }
    String category = value.trim().toLowerCase(Locale.ROOT);
    Set<String> configuredCategories =
        configuration.getFeedback().getCategories().stream()
            .map(PlatformConfiguration.Option::getValue)
            .filter(option -> option != null && !option.isBlank())
            .map(option -> option.trim().toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());
    if (!configuredCategories.isEmpty() && !configuredCategories.contains(category)) {
      throw DomainErrors.validation("category is not configured: " + category);
    }
    return category;
  }

  private String normalizeText(String value, String field) {
    if (value == null || value.isBlank()) {
      throw DomainErrors.validation(field + " is required.");
    }
    return value.trim();
  }
}
