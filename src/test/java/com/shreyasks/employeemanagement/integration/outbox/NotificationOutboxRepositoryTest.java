package com.shreyasks.employeemanagement.integration.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class NotificationOutboxRepositoryTest {

  @Test
  void marksMessageDeadLetteredWhenConfiguredAttemptLimitIsReached() {
    NamedParameterJdbcTemplate jdbc = org.mockito.Mockito.mock(NamedParameterJdbcTemplate.class);
    when(jdbc.update(anyString(), any(MapSqlParameterSource.class))).thenReturn(1);
    NotificationOutboxRepository repository = new NotificationOutboxRepository(jdbc);

    repository.markFailed(UUID.randomUUID(), 25, 25, "transport failure");

    ArgumentCaptor<MapSqlParameterSource> parameters =
        ArgumentCaptor.forClass(MapSqlParameterSource.class);
    verify(jdbc).update(anyString(), parameters.capture());
    assertThat(parameters.getValue().getValue("deadLetter")).isEqualTo(true);
    assertThat(parameters.getValue().getValue("error")).isEqualTo("transport failure");
  }

  @Test
  void schedulesRetryBeforeTheAttemptLimit() {
    NamedParameterJdbcTemplate jdbc = org.mockito.Mockito.mock(NamedParameterJdbcTemplate.class);
    when(jdbc.update(anyString(), any(MapSqlParameterSource.class))).thenReturn(1);
    NotificationOutboxRepository repository = new NotificationOutboxRepository(jdbc);

    repository.markFailed(UUID.randomUUID(), 3, 25, "temporary failure");

    ArgumentCaptor<MapSqlParameterSource> parameters =
        ArgumentCaptor.forClass(MapSqlParameterSource.class);
    verify(jdbc).update(anyString(), parameters.capture());
    assertThat(parameters.getValue().getValue("deadLetter")).isEqualTo(false);
    assertThat(parameters.getValue().getValue("nextAttempt")).isNotNull();
  }

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  void writesAuditWhenDeadLetterIsReplayed() {
    NamedParameterJdbcTemplate jdbc = org.mockito.Mockito.mock(NamedParameterJdbcTemplate.class);
    UUID id = UUID.randomUUID();
    when(jdbc.query(anyString(), anyMap(), any(RowMapper.class))).thenReturn(List.of(id));
    when(jdbc.update(anyString(), any(MapSqlParameterSource.class))).thenReturn(1);
    NotificationOutboxRepository repository = new NotificationOutboxRepository(jdbc);

    boolean replayed =
        repository.replayDeadLetter(id, "admin-subject", "Corrected routing configuration", "req-1");

    assertThat(replayed).isTrue();
    ArgumentCaptor<MapSqlParameterSource> parameters =
        ArgumentCaptor.forClass(MapSqlParameterSource.class);
    verify(jdbc).update(contains("INSERT INTO notification_outbox_admin_audit"), parameters.capture());
    assertThat(parameters.getValue().getValue("actor")).isEqualTo("admin-subject");
    assertThat(parameters.getValue().getValue("action")).isEqualTo("REPLAY");
    assertThat(parameters.getValue().getValue("reason")).isEqualTo("Corrected routing configuration");
  }

  @Test
  @SuppressWarnings({"rawtypes", "unchecked"})
  void doesNotWriteAuditForMessageThatIsNotDeadLettered() {
    NamedParameterJdbcTemplate jdbc = org.mockito.Mockito.mock(NamedParameterJdbcTemplate.class);
    when(jdbc.query(anyString(), anyMap(), any(RowMapper.class))).thenReturn(List.of());
    NotificationOutboxRepository repository = new NotificationOutboxRepository(jdbc);

    assertThat(repository.replayDeadLetter(UUID.randomUUID(), "admin-subject", "A sufficiently long reason", null))
        .isFalse();

    verify(jdbc, never()).update(anyString(), any(MapSqlParameterSource.class));
  }
}
