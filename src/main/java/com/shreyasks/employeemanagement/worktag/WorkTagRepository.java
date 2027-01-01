package com.shreyasks.employeemanagement.worktag;

import com.shreyasks.employeemanagement.exception.ApiException;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
@Slf4j
public class WorkTagRepository {

  private static final String COLUMNS = "id, name, description, created_at, updated_at";

  private static final RowMapper<WorkTag> MAPPER =
      (result, row) ->
          new WorkTag(
              result.getObject("id", UUID.class),
              result.getString("name"),
              result.getString("description"),
              instant(result, "created_at"),
              instant(result, "updated_at"));

  private final NamedParameterJdbcTemplate jdbc;

  public List<WorkTag> list() {
    return jdbc.query("SELECT " + COLUMNS + " FROM work_tags ORDER BY name, id", Map.of(), MAPPER);
  }

  public WorkTag create(WorkTag value) {
    try {
      return jdbc.queryForObject(
          "INSERT INTO work_tags (name,description) VALUES (:name,:description) "
              + "RETURNING "
              + COLUMNS,
          Map.of("name", value.getName(), "description", value.getDescription()),
          MAPPER);
    } catch (DataIntegrityViolationException error) {
      log.warn("work_tag_create_conflict");
      throw new ApiException(ApiErrorCode.WORK_TAG_CONFLICT);
    }
  }

  public WorkTag update(UUID id, WorkTag value) {
    try {
      return jdbc
          .query(
              "UPDATE work_tags SET name=:name,description=:description,updated_at=now() "
                  + "WHERE id=:id RETURNING "
                  + COLUMNS,
              Map.of("id", id, "name", value.getName(), "description", value.getDescription()),
              MAPPER)
          .stream()
          .findFirst()
          .orElseThrow(
              () -> new ApiException(ApiErrorCode.WORK_TAG_NOT_FOUND));
    } catch (DataIntegrityViolationException error) {
      log.warn("work_tag_update_conflict workTagId={}", id);
      throw new ApiException(ApiErrorCode.WORK_TAG_CONFLICT);
    }
  }

  /** Adds the tag, or gives the one with this name the description. Null keeps the current one. */
  ImportOutcome addOrDescribe(String name, String description) {
    // No row comes back when nothing changes; xmax is 0 only on an inserted row.
    return jdbc
        .query(
            "INSERT INTO work_tags (name, description) VALUES (:name, COALESCE(:description, '')) "
                + "ON CONFLICT (name) DO UPDATE SET description = EXCLUDED.description, "
                + "updated_at = now() "
                + "WHERE :description IS NOT NULL AND work_tags.description <> EXCLUDED.description "
                + "RETURNING (xmax = 0) AS added",
            new MapSqlParameterSource("name", name)
                .addValue("description", description, Types.VARCHAR),
            (result, row) ->
                result.getBoolean("added") ? ImportOutcome.ADDED : ImportOutcome.UPDATED)
        .stream()
        .findFirst()
        .orElse(ImportOutcome.UNCHANGED);
  }

  enum ImportOutcome {
    ADDED,
    UPDATED,
    UNCHANGED
  }

  public void delete(UUID id) {
    if (jdbc.update("DELETE FROM work_tags WHERE id=:id", Map.of("id", id)) == 0) {
      throw new ApiException(ApiErrorCode.WORK_TAG_NOT_FOUND);
    }
  }

  public boolean existsByName(String name) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM work_tags WHERE name=:name)",
            Map.of("name", name),
            Boolean.class));
  }

  private static Instant instant(ResultSet result, String column) throws SQLException {
    return result.getObject(column, OffsetDateTime.class).toInstant();
  }
}
