package com.shreyasks.employeemanagement.holiday;

import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class HolidayRepository {

  private static final String COLUMNS =
      "id, holiday_date, name, country_code, location_id, created_at, updated_at";

  private static final RowMapper<Holiday> MAPPER =
      (result, row) ->
          new Holiday(
              result.getObject("id", UUID.class),
              result.getObject("holiday_date", LocalDate.class),
              result.getString("name"),
              result.getString("country_code"),
              result.getObject("location_id", UUID.class),
              instant(result, "created_at"),
              instant(result, "updated_at"));

  private final NamedParameterJdbcTemplate jdbc;

  List<Holiday> list() {
    return jdbc.query(
        "SELECT "
            + COLUMNS
            + " FROM holidays ORDER BY holiday_date, country_code NULLS FIRST, location_id",
        Map.of(),
        MAPPER);
  }

  /** Every region's holidays, both ends included. */
  public List<Holiday> between(LocalDate from, LocalDate to) {
    return jdbc.query(
        "SELECT " + COLUMNS + " FROM holidays WHERE holiday_date BETWEEN :from AND :to",
        Map.of("from", from, "to", to),
        MAPPER);
  }

  Holiday create(LocalDate date, String name, HolidayRegion region) {
    try {
      return jdbc.queryForObject(
          "INSERT INTO holidays (holiday_date, name, country_code, location_id) "
              + "VALUES (:date, :name, :country, :location) RETURNING "
              + COLUMNS,
          parameters(date, name, region),
          MAPPER);
    } catch (DuplicateKeyException error) {
      throw DomainErrors.of(ApiErrorCode.HOLIDAY_CONFLICT);
    }
  }

  /** Adds the holiday, or gives the region's one already on that date this name. */
  ImportOutcome addOrRename(LocalDate date, String name, HolidayRegion region) {
    // No row comes back when the date already has this name; xmax is 0 only on an inserted row.
    return jdbc
        .query(
            "INSERT INTO holidays (holiday_date, name, country_code, location_id) "
                + "VALUES (:date, :name, :country, :location) "
                + "ON CONFLICT ON CONSTRAINT holidays_date_region_unique "
                + "DO UPDATE SET name = EXCLUDED.name, updated_at = now() "
                + "WHERE holidays.name <> EXCLUDED.name RETURNING (xmax = 0) AS added",
            parameters(date, name, region),
            (result, row) ->
                result.getBoolean("added") ? ImportOutcome.ADDED : ImportOutcome.RENAMED)
        .stream()
        .findFirst()
        .orElse(ImportOutcome.UNCHANGED);
  }

  enum ImportOutcome {
    ADDED,
    RENAMED,
    UNCHANGED
  }

  Holiday update(UUID id, LocalDate date, String name, HolidayRegion region) {
    try {
      return jdbc
          .query(
              "UPDATE holidays SET holiday_date = :date, name = :name, "
                  + "country_code = :country, location_id = :location, updated_at = now() "
                  + "WHERE id = :id RETURNING "
                  + COLUMNS,
              parameters(date, name, region).addValue("id", id),
              MAPPER)
          .stream()
          .findFirst()
          .orElseThrow(() -> DomainErrors.of(ApiErrorCode.HOLIDAY_NOT_FOUND));
    } catch (DuplicateKeyException error) {
      throw DomainErrors.of(ApiErrorCode.HOLIDAY_CONFLICT);
    }
  }

  void delete(UUID id) {
    if (jdbc.update("DELETE FROM holidays WHERE id = :id", Map.of("id", id)) == 0) {
      throw DomainErrors.of(ApiErrorCode.HOLIDAY_NOT_FOUND);
    }
  }

  private static MapSqlParameterSource parameters(
      LocalDate date, String name, HolidayRegion region) {
    return new MapSqlParameterSource("date", date)
        .addValue("name", name)
        .addValue("country", region.countryCode(), Types.VARCHAR)
        .addValue("location", region.locationId(), Types.OTHER);
  }

  private static Instant instant(ResultSet result, String column) throws SQLException {
    return result.getObject(column, OffsetDateTime.class).toInstant();
  }
}
