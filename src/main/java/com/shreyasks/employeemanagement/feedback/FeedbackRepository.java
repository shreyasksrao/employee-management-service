package com.shreyasks.employeemanagement.feedback;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class FeedbackRepository {

  private static final String SELECT_COLUMNS =
      "SELECT feedback.id, feedback.employee_id, feedback.manager_id, "
          + "feedback.reviewer_employee_id, feedback.category, feedback.subject, feedback.prompt, "
          + "feedback.status, feedback.response_message, feedback.created_at, feedback.submitted_at, "
          + "concat_ws(' ', employee.first_name, employee.last_name) AS employee_name, "
          + "employee.employee_code, "
          + "concat_ws(' ', manager.first_name, manager.last_name) AS manager_name, "
          + "manager.employee_code AS manager_code, "
          + "concat_ws(' ', reviewer.first_name, reviewer.last_name) AS reviewer_name, "
          + "reviewer.employee_code AS reviewer_code "
          + "FROM employee_feedback_requests feedback "
          + "JOIN employees employee ON employee.id = feedback.employee_id "
          + "JOIN employees manager ON manager.id = feedback.manager_id "
          + "JOIN employees reviewer ON reviewer.id = feedback.reviewer_employee_id ";

  private final NamedParameterJdbcTemplate jdbc;

  public List<Feedback> createRequests(
      UUID managerId,
      UUID employeeId,
      String category,
      String subject,
      String prompt,
      List<UUID> reviewerIds) {
    List<Feedback> created = new ArrayList<>();
    for (UUID reviewerId : reviewerIds) {
      UUID id =
          jdbc.queryForObject(
              "INSERT INTO employee_feedback_requests "
                  + "(manager_id, employee_id, reviewer_employee_id, category, subject, prompt) "
                  + "VALUES (:managerId, :employeeId, :reviewerId, :category, :subject, :prompt) "
                  + "RETURNING id",
              new MapSqlParameterSource()
                  .addValue("managerId", managerId)
                  .addValue("employeeId", employeeId)
                  .addValue("reviewerId", reviewerId)
                  .addValue("category", category)
                  .addValue("subject", subject)
                  .addValue("prompt", prompt),
              UUID.class);
      created.add(find(id));
    }
    return List.copyOf(created);
  }

  public List<Feedback> receivedBy(UUID employeeId) {
    return list(
        "WHERE feedback.employee_id = :employeeId AND feedback.status = 'COMPLETED' ",
        Map.of("employeeId", employeeId));
  }

  public List<Feedback> givenBy(UUID managerId) {
    return list("WHERE feedback.manager_id = :managerId ", Map.of("managerId", managerId));
  }

  public List<Feedback> assignedTo(UUID reviewerId) {
    return list(
        "WHERE feedback.reviewer_employee_id = :reviewerId ", Map.of("reviewerId", reviewerId));
  }

  public Feedback find(UUID id) {
    return jdbc
        .query(SELECT_COLUMNS + "WHERE feedback.id = :id", Map.of("id", id), mapper())
        .stream()
        .findFirst()
        .orElseThrow(DomainErrors::feedbackRequestNotFound);
  }

  public Feedback complete(UUID id, UUID reviewerId, String responseMessage) {
    int updated =
        jdbc.update(
            "UPDATE employee_feedback_requests "
                + "SET status = 'COMPLETED', response_message = :responseMessage, "
                + "submitted_at = now() "
                + "WHERE id = :id AND reviewer_employee_id = :reviewerId AND status = 'PENDING'",
            new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("reviewerId", reviewerId)
                .addValue("responseMessage", responseMessage));
    if (updated != 1) {
      throw DomainErrors.feedbackRequestConflict();
    }
    return find(id);
  }

  private List<Feedback> list(String where, Map<String, ?> parameters) {
    return jdbc.query(
        SELECT_COLUMNS + where + "ORDER BY feedback.created_at DESC, feedback.id DESC",
        parameters,
        mapper());
  }

  private RowMapper<Feedback> mapper() {
    return (result, row) -> map(result);
  }

  private Feedback map(ResultSet result) throws SQLException {
    Feedback feedback = new Feedback();
    feedback.setId(result.getObject("id", UUID.class));
    feedback.setEmployeeId(result.getObject("employee_id", UUID.class));
    feedback.setEmployeeName(result.getString("employee_name"));
    feedback.setEmployeeCode(result.getString("employee_code"));
    feedback.setManagerId(result.getObject("manager_id", UUID.class));
    feedback.setManagerName(result.getString("manager_name"));
    feedback.setManagerCode(result.getString("manager_code"));
    feedback.setReviewerEmployeeId(result.getObject("reviewer_employee_id", UUID.class));
    feedback.setReviewerName(result.getString("reviewer_name"));
    feedback.setReviewerCode(result.getString("reviewer_code"));
    feedback.setCategory(result.getString("category"));
    feedback.setSubject(result.getString("subject"));
    feedback.setPrompt(result.getString("prompt"));
    feedback.setStatus(result.getString("status"));
    feedback.setResponseMessage(result.getString("response_message"));
    feedback.setCreatedAt(result.getObject("created_at", OffsetDateTime.class).toInstant());
    OffsetDateTime submittedAt = result.getObject("submitted_at", OffsetDateTime.class);
    feedback.setSubmittedAt(submittedAt == null ? null : submittedAt.toInstant());
    return feedback;
  }
}
