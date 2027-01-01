package com.shreyasks.employeemanagement.feedback;

import com.shreyasks.employeemanagement.http.EmployeeAccess;
import com.shreyasks.employeemanagement.http.InternalApiKeyFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class FeedbackController {

  private final FeedbackService service;

  @GetMapping("/api/v1/feedback/received")
  public List<Feedback> received(HttpServletRequest request) {
    return service.receivedBy(employeeId(request));
  }

  @GetMapping("/api/v1/feedback/given")
  public List<Feedback> given(HttpServletRequest request) {
    return service.givenBy(employeeId(request), managerRole(request));
  }

  @GetMapping("/api/v1/feedback/assigned")
  public List<Feedback> assigned(HttpServletRequest request) {
    return service.assignedTo(employeeId(request));
  }

  @PostMapping("/api/v1/employees/{employeeId}/feedback-requests")
  @ResponseStatus(HttpStatus.CREATED)
  public List<Feedback> createRequest(
      @PathVariable UUID employeeId,
      @Valid @RequestBody FeedbackRequest feedbackRequest,
      HttpServletRequest request) {
    return service.createRequests(
        employeeId(request), managerRole(request), employeeId, feedbackRequest);
  }

  @PostMapping("/api/v1/feedback-requests/{requestId}/response")
  public Feedback respond(
      @PathVariable UUID requestId,
      @Valid @RequestBody FeedbackResponseRequest response,
      HttpServletRequest request) {
    return service.submitResponse(requestId, employeeId(request), response);
  }

  private UUID employeeId(HttpServletRequest request) {
    return (UUID) request.getAttribute(EmployeeAccess.EMPLOYEE_ATTRIBUTE);
  }

  private boolean managerRole(HttpServletRequest request) {
    return Boolean.TRUE.equals(request.getAttribute(InternalApiKeyFilter.MANAGER_ATTRIBUTE));
  }
}
