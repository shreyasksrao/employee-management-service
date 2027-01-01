package com.shreyasks.employeemanagement.integration.outbox;

import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.ACTION_REPLAY;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.ADMIN_DEAD_LETTERS_PATH;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.ADMIN_REQUIRED_FAILURE;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.AUDIT_PATH_SEGMENT;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.DEFAULT_PAGE_SIZE;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.INVALID_PAGE_FAILURE;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.INVALID_REPLAY_REASON_FAILURE;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.MIN_REPLAY_REASON_LENGTH;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.MAX_PAGE_SIZE;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.REQUEST_ID_HEADER;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.REQUEST_ID_MAX_LENGTH;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.REPLAY_QUEUED_STATUS;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.REPLAY_PATH_SEGMENT;

import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.ApiException;
import com.shreyasks.employeemanagement.http.EmployeeAccess;
import com.shreyasks.employeemanagement.http.InternalApiKeyFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Restricted platform-admin operations for notification producer messages. */
@RestController
@RequiredArgsConstructor
@Slf4j
@RequestMapping(ADMIN_DEAD_LETTERS_PATH)
public class NotificationOutboxAdminController {

  private final NotificationOutboxRepository repository;

  @GetMapping
  public ResponseEntity<NotificationOutboxDeadLetterPage> deadLetters(
      HttpServletRequest request,
      @RequestParam(defaultValue = "0") int offset,
      @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int limit) {
    requireAdmin(request);
    if (offset < 0 || limit < 1) {
      throw new ApiException(ApiErrorCode.INVALID_QUERY_PARAMETER, INVALID_PAGE_FAILURE);
    }
    int boundedLimit = Math.min(limit, MAX_PAGE_SIZE);
    List<NotificationOutboxRepository.DeadLetter> messages =
        repository.listDeadLetters(boundedLimit, offset);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(
            new NotificationOutboxDeadLetterPage(
                messages, offset, boundedLimit, repository.countDeadLetters()));
  }

  @PostMapping("/{id}/" + REPLAY_PATH_SEGMENT)
  public ResponseEntity<NotificationOutboxReplayResponse> replay(
      @PathVariable UUID id,
      @Valid @RequestBody NotificationOutboxReplayRequest replay,
      HttpServletRequest request) {
    requireAdmin(request);
    String reason = replay.getReason().trim();
    if (reason.length() < MIN_REPLAY_REASON_LENGTH) {
      throw new ApiException(ApiErrorCode.VALIDATION_FAILED, INVALID_REPLAY_REASON_FAILURE);
    }
    String actor = (String) request.getAttribute(EmployeeAccess.SUBJECT_ATTRIBUTE);
    String requestId = request.getHeader(REQUEST_ID_HEADER);
    if (requestId != null && requestId.length() > REQUEST_ID_MAX_LENGTH) {
      requestId = requestId.substring(0, REQUEST_ID_MAX_LENGTH);
    }
    if (!repository.replayDeadLetter(id, actor, reason, requestId)) {
      throw new ApiException(ApiErrorCode.NOTIFICATION_OUTBOX_NOT_REPLAYABLE);
    }
    log.warn(
        "notification_outbox_dead_letter_replayed outboxId={} actor={} action={}",
        id,
        actor,
        ACTION_REPLAY);
    return ResponseEntity.status(HttpStatus.ACCEPTED)
        .cacheControl(CacheControl.noStore())
        .body(new NotificationOutboxReplayResponse(id, REPLAY_QUEUED_STATUS));
  }

  @GetMapping("/{id}/" + AUDIT_PATH_SEGMENT)
  public ResponseEntity<NotificationOutboxAuditPage> replayAudit(
      @PathVariable UUID id,
      HttpServletRequest request,
      @RequestParam(defaultValue = "0") int offset,
      @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int limit) {
    requireAdmin(request);
    if (offset < 0 || limit < 1) {
      throw new ApiException(ApiErrorCode.INVALID_QUERY_PARAMETER, INVALID_PAGE_FAILURE);
    }
    int boundedLimit = Math.min(limit, MAX_PAGE_SIZE);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(
            new NotificationOutboxAuditPage(
                repository.listReplayAudit(id, boundedLimit, offset),
                offset,
                boundedLimit,
                repository.countReplayAudit(id)));
  }

  private void requireAdmin(HttpServletRequest request) {
    if (!Boolean.TRUE.equals(request.getAttribute(InternalApiKeyFilter.ADMIN_ATTRIBUTE))) {
      throw new ApiException(ApiErrorCode.FORBIDDEN, ADMIN_REQUIRED_FAILURE);
    }
  }
}
