package com.shreyasks.employeemanagement.exception;

/** Canonical API error identifiers, HTTP statuses, and public descriptions. */
public enum ApiErrorCode {
  UNAUTHORIZED("unauthorized", 401, "Authentication is required."),
  AUTHENTICATION_UNAVAILABLE(
      "authentication_unavailable", 503, "Sign-in cannot be verified right now. Try again shortly."),
  EMPLOYEE_NOT_LINKED(
      "employee_not_linked", 403, "The authenticated account is not linked to an employee."),
  FORBIDDEN("forbidden", 403, "You are not authorized to perform this operation."),
  INVALID_EMPLOYEE_ID("invalid_employee_id", 400, "Employee id must be a UUID."),
  INVALID_QUERY_PARAMETER(
      "invalid_query_parameter", 400, "A query parameter is missing or has an invalid value."),
  VALIDATION_FAILED("validation_failed", 400, "The request contains invalid data."),
  EMPLOYEE_NOT_FOUND("employee_not_found", 404, "Employee was not found."),
  NOT_FOUND("not_found", 404, "The requested resource was not found."),
  EMPLOYEE_CONFLICT("employee_conflict", 409, "Employee code or email already exists."),
  STALE_EMPLOYEE_RECORD(
      "stale_employee_record",
      409,
      "This employee record changed since it was loaded. Reload it and retry the correction."),
  INVALID_MANAGER_ASSIGNMENT(
      "invalid_manager_assignment",
      400,
      "An employee cannot be assigned to themselves or to one of their reports."),
  INVALID_EMPLOYEE_REFERENCE(
      "invalid_employee_reference", 400, "Manager id must reference an existing employee."),
  IDENTITY_CONFLICT(
      "identity_conflict", 409, "Identity user is already linked to another employee."),
  IDENTITY_LINKED(
      "identity_linked", 409, "Unlink the employee identity before deleting the employee."),
  EMPLOYEE_HAS_REPORTS(
      "employee_has_reports", 409, "Reassign this employee's reports before deleting them."),
  TIME_ENTRIES_LINKED(
      "time_entries_linked",
      409,
      "Remove or archive this employee's time entries, attendance, leave, expenses, and feedback requests first."),
  TIME_ENTRY_NOT_FOUND("time_entry_not_found", 404, "Time entry was not found."),
  TIME_ENTRY_OVERLAP(
      "time_entry_overlap", 409, "Work entries for one employee cannot overlap."),
  TIME_ENTRY_ON_LEAVE(
      "time_entry_on_leave", 409, "Work cannot be recorded on a day of approved leave."),
  TIME_ENTRY_DAY_LIMIT(
      "time_entry_day_limit", 409, "Work entries for one day cannot add up to more than 24 hours."),
  LEAVE_NOT_FOUND("leave_not_found", 404, "Leave was not found."),
  EXPENSE_NOT_FOUND("expense_not_found", 404, "Expense was not found."),
  NOTIFICATION_NOT_FOUND("notification_not_found", 404, "Notification was not found."),
  NOTIFICATION_OUTBOX_NOT_REPLAYABLE(
      "notification_outbox_not_replayable", 409, "The outbox message is not currently dead-lettered."),
  APPROVAL_NOT_FOUND("approval_not_found", 404, "Approval request was not found."),
  APPROVAL_CONFLICT("approval_conflict", 409, "This approval request is no longer pending."),
  FEEDBACK_REQUEST_NOT_FOUND(
      "feedback_request_not_found", 404, "Feedback request was not found."),
  FEEDBACK_REQUEST_CONFLICT(
      "feedback_request_conflict", 409, "This feedback request has already been answered."),
  APPROVER_NOT_CONFIGURED(
      "approver_not_configured", 409, "No eligible approver is assigned to this request."),
  WORK_TAG_CONFLICT("work_tag_conflict", 409, "A work tag with this name already exists."),
  WORK_TAG_NOT_FOUND("work_tag_not_found", 404, "Work tag was not found."),
  HOLIDAY_CONFLICT("holiday_conflict", 409, "A holiday on this date already exists for this region."),
  HOLIDAY_NOT_FOUND("holiday_not_found", 404, "Holiday was not found."),
  LOCATION_CONFLICT("location_conflict", 409, "This country already has a location with this name."),
  LOCATION_NOT_FOUND("location_not_found", 404, "Location was not found."),
  LOCATION_IN_USE(
      "location_in_use", 409, "Employees or holidays use this location, so it cannot be deleted."),
  CONFLICT("conflict", 409, "The request conflicts with existing data."),
  METHOD_NOT_ALLOWED("method_not_allowed", 405, "This HTTP method is not supported for the resource."),
  UNSUPPORTED_MEDIA_TYPE(
      "unsupported_media_type", 415, "The request content type is not supported."),
  NOT_ACCEPTABLE("not_acceptable", 406, "The requested response format is not supported."),
  INTERNAL_ERROR("internal_error", 500, "Unable to process the request.");

  private final String code;
  private final int status;
  private final String description;

  ApiErrorCode(String code, int status, String description) {
    this.code = code;
    this.status = status;
    this.description = description;
  }

  public String code() {
    return code;
  }

  public int status() {
    return status;
  }

  public String description() {
    return description;
  }
}
