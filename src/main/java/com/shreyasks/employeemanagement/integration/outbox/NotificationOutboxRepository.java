package com.shreyasks.employeemanagement.integration.outbox;

import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.ACTION_REPLAY;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.TRANSPORT_PUBLISH_FAILURE;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class NotificationOutboxRepository {

  private final NamedParameterJdbcTemplate jdbc;

  public void enqueue(String aggregateKey, String eventPayload) {
    jdbc.update(
        "INSERT INTO notification_outbox (aggregate_key, event_payload) "
            + "VALUES (:aggregateKey, CAST(:payload AS jsonb))",
        Map.of("aggregateKey", aggregateKey, "payload", eventPayload));
  }

  @Transactional
  public List<OutboxMessage> claimBatch(int batchSize) {
    return jdbc.query(
        "WITH due AS (SELECT id FROM notification_outbox WHERE published_at IS NULL "
            + "AND dead_lettered_at IS NULL "
            + "AND next_attempt_at<=now() AND (claimed_until IS NULL OR claimed_until<now()) "
            + "ORDER BY created_at FOR UPDATE SKIP LOCKED LIMIT :batchSize) "
            + "UPDATE notification_outbox o SET claimed_until=now() + interval '30 seconds', "
            + "attempts=o.attempts+1 FROM due WHERE o.id=due.id "
            + "RETURNING o.id, o.aggregate_key, o.event_payload::text AS payload, o.attempts",
        Map.of("batchSize", batchSize),
        (rs, row) ->
            new OutboxMessage(
                rs.getObject("id", UUID.class),
                rs.getString("aggregate_key"),
                rs.getString("payload"),
                rs.getInt("attempts")));
  }

  public void markPublished(UUID id) {
    jdbc.update(
        "UPDATE notification_outbox SET published_at=now(), claimed_until=NULL, last_error=NULL "
            + "WHERE id=:id AND published_at IS NULL",
        Map.of("id", id));
  }

  public void markFailed(UUID id, int attempts, int maxAttempts, String error) {
    long delaySeconds = Math.min(3600, 1L << Math.min(attempts, 12));
    String detail = error == null || error.isBlank() ? TRANSPORT_PUBLISH_FAILURE : error;
    if (detail.length() > 500) detail = detail.substring(0, 500);
    jdbc.update(
        "UPDATE notification_outbox SET claimed_until=NULL, "
            + "dead_lettered_at=CASE WHEN :deadLetter THEN now() ELSE NULL END, "
            + "next_attempt_at=CASE WHEN :deadLetter THEN next_attempt_at ELSE :nextAttempt END, "
            + "last_error=:error WHERE id=:id AND published_at IS NULL",
        new MapSqlParameterSource()
            .addValue("id", id)
            .addValue("deadLetter", attempts >= maxAttempts)
            .addValue(
                "nextAttempt",
                OffsetDateTime.ofInstant(java.time.Instant.now().plusSeconds(delaySeconds), ZoneOffset.UTC))
            .addValue("error", detail));
  }

  public List<DeadLetter> listDeadLetters(int limit, int offset) {
    return jdbc.query(
        "SELECT id, attempts, last_error, created_at, dead_lettered_at "
            + "FROM notification_outbox WHERE dead_lettered_at IS NOT NULL "
            + "ORDER BY dead_lettered_at DESC LIMIT :limit OFFSET :offset",
        Map.of("limit", limit, "offset", offset),
        (rs, row) ->
            new DeadLetter(
                rs.getObject("id", UUID.class),
                rs.getInt("attempts"),
                rs.getString("last_error"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("dead_lettered_at").toInstant()));
  }

  /** Messages still waiting to be sent: neither published nor dead-lettered. */
  public long countPending() {
    Long count =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM notification_outbox "
                + "WHERE published_at IS NULL AND dead_lettered_at IS NULL",
            Map.of(),
            Long.class);
    return count == null ? 0 : count;
  }

  /** Age in seconds of the oldest message still waiting to be sent; 0 when none are waiting. */
  public double oldestPendingAgeSeconds() {
    Double age =
        jdbc.queryForObject(
            "SELECT COALESCE(EXTRACT(EPOCH FROM now() - MIN(created_at)), 0) "
                + "FROM notification_outbox WHERE published_at IS NULL AND dead_lettered_at IS NULL",
            Map.of(),
            Double.class);
    return age == null ? 0 : age;
  }

  public long countDeadLetters() {
    Long count =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM notification_outbox WHERE dead_lettered_at IS NOT NULL",
            Map.of(),
            Long.class);
    return count == null ? 0 : count;
  }

  public List<ReplayAudit> listReplayAudit(UUID id, int limit, int offset) {
    return jdbc.query(
        "SELECT actor_subject, action, reason, request_id, created_at "
            + "FROM notification_outbox_admin_audit WHERE outbox_id=:id "
            + "ORDER BY created_at DESC LIMIT :limit OFFSET :offset",
        Map.of("id", id, "limit", limit, "offset", offset),
        (rs, row) ->
            new ReplayAudit(
                rs.getString("actor_subject"),
                rs.getString("action"),
                rs.getString("reason"),
                rs.getString("request_id"),
                rs.getTimestamp("created_at").toInstant()));
  }

  public long countReplayAudit(UUID id) {
    Long count =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM notification_outbox_admin_audit WHERE outbox_id=:id",
            Map.of("id", id),
            Long.class);
    return count == null ? 0 : count;
  }

  @Transactional
  public boolean replayDeadLetter(
      UUID id, String actorSubject, String reason, String requestId) {
    List<UUID> replayed =
        jdbc.query(
            "UPDATE notification_outbox SET attempts=0, next_attempt_at=now(), "
                + "claimed_until=NULL, dead_lettered_at=NULL, last_error=NULL "
                + "WHERE id=:id AND dead_lettered_at IS NOT NULL AND published_at IS NULL "
                + "RETURNING id",
            Map.of("id", id),
            (rs, row) -> rs.getObject("id", UUID.class));
    if (replayed.isEmpty()) {
      return false;
    }
    jdbc.update(
        "INSERT INTO notification_outbox_admin_audit "
            + "(outbox_id, actor_subject, action, reason, request_id) "
            + "VALUES (:id, :actor, :action, :reason, :requestId)",
        new MapSqlParameterSource()
            .addValue("id", id)
            .addValue("actor", actorSubject)
            .addValue("action", ACTION_REPLAY)
            .addValue("reason", reason)
            .addValue("requestId", requestId));
    return true;
  }

  public record DeadLetter(
      UUID id,
      int attempts,
      String lastError,
      java.time.Instant createdAt,
      java.time.Instant deadLetteredAt) {}

  public record ReplayAudit(
      String actorSubject, String action, String reason, String requestId, java.time.Instant createdAt) {}
}
