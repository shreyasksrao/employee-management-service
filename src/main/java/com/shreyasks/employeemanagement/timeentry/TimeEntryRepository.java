package com.shreyasks.employeemanagement.timeentry;

import com.shreyasks.employeemanagement.configuration.BusinessTime;
import com.shreyasks.employeemanagement.exception.ApiException;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.http.PageResponse;
import com.shreyasks.employeemanagement.location.WorkCalendars;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
@Slf4j
public class TimeEntryRepository {

  private static final double MILLISECONDS_PER_HOUR = 3_600_000.0;

  private static final long MILLISECONDS_PER_DAY = 86_400_000L;

  private final NamedParameterJdbcTemplate jdbc;

  private final AttendanceRepository attendanceRepository;

  private final BusinessTime businessTime;

  private final WorkCalendars workCalendars;

  @Transactional
  public TimeEntry create(UUID employeeId, TimeEntry value) {
    lockEmployee(employeeId);
    ensureNoOverlap(employeeId, value.getStartTime(), value.getEndTime(), null);
    ensureNotOnLeave(employeeId, dateOf(value.getStartTime()));

    Instant now = Instant.now();
    UUID attendanceId =
        attendanceRepository.lockOrCreate(
            employeeId, dateOf(value.getStartTime()), value.getStartTime(), value.getEndTime());
    TimeEntry stored =
        new TimeEntry(
            UUID.randomUUID(),
            employeeId,
            value.getStartTime(),
            value.getEndTime(),
            value.getWorkDescription(),
            value.getWorkTag(),
            now,
            now);
    insert(stored, attendanceId);
    attendanceRepository.recompute(attendanceId);
    ensureDayLimit(attendanceId);
    markMonthDirty(monthOf(stored.getStartTime()));
    log.debug(
        "Created work entry {} for employee {} on {}",
        stored.getId(),
        employeeId,
        dateOf(stored.getStartTime()));
    return stored;
  }

  public TimeEntryPage list(
      UUID employeeId, String tag, Instant from, Instant to, int limit, int offset) {
    Filter filter = filter(employeeId, tag, from, to);
    Long total =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM employee_work_entries AS entry " + filter.sql(),
            filter.parameters(),
            Long.class);
    String sql =
        "SELECT entry.id, entry.employee_id, entry.start_time, entry.end_time, "
            + "entry.work_description, entry.work_tag, entry.created_at, entry.updated_at "
            + "FROM employee_work_entries AS entry "
            + filter.sql()
            + " ORDER BY entry.start_time DESC, entry.id DESC LIMIT :limit OFFSET :offset";
    Map<String, Object> parameters = new HashMap<>(filter.parameters());
    parameters.put("limit", limit);
    parameters.put("offset", offset);
    List<TimeEntry> entries = jdbc.query(sql, parameters, (result, row) -> toTimeEntry(result));
    return new TimeEntryPage(
        entries, new PageResponse.Pagination(total == null ? 0 : total, limit, offset));
  }

  @Transactional
  public TimeEntry update(UUID id, TimeEntry value) {
    TimeEntryWithAttendance stored = findForUpdate(id);
    lockEmployee(stored.entry().getEmployeeId());
    ensureNoOverlap(
        stored.entry().getEmployeeId(), value.getStartTime(), value.getEndTime(), id);

    LocalDate sourceDate = stored.attendanceDate();
    LocalDate targetDate = dateOf(value.getStartTime());
    ensureNotOnLeave(stored.entry().getEmployeeId(), targetDate);
    UUID targetAttendanceId = stored.attendanceId();
    if (!sourceDate.equals(targetDate)) {
      targetAttendanceId =
          attendanceRepository.lockOrCreate(
              stored.entry().getEmployeeId(),
              targetDate,
              value.getStartTime(),
              value.getEndTime());
    }

    Instant now = Instant.now();
    TimeEntry replacement =
        new TimeEntry(
            stored.entry().getId(),
            stored.entry().getEmployeeId(),
            value.getStartTime(),
            value.getEndTime(),
            value.getWorkDescription(),
            value.getWorkTag(),
            stored.entry().getCreatedAt(),
            now);
    jdbc.update(
        "UPDATE employee_work_entries SET attendance_id = :attendanceId, "
            + "start_time = :startTime, end_time = :endTime, "
            + "work_description = :workDescription, work_tag = :workTag, updated_at = :updatedAt "
            + "WHERE id = :id",
        entryParameters(replacement, targetAttendanceId));

    attendanceRepository.recompute(stored.attendanceId());
    if (!sourceDate.equals(targetDate)) {
      attendanceRepository.recompute(targetAttendanceId);
      markMonthDirty(monthOf(stored.entry().getStartTime()));
    }
    ensureDayLimit(targetAttendanceId);
    markMonthDirty(monthOf(replacement.getStartTime()));
    log.debug("Updated work entry {} for employee {}", id, replacement.getEmployeeId());
    return replacement;
  }

  @Transactional
  public void delete(UUID id) {
    TimeEntryWithAttendance stored = findForUpdate(id);
    lockEmployee(stored.entry().getEmployeeId());
    jdbc.update("DELETE FROM employee_work_entries WHERE id = :id", Map.of("id", id));
    attendanceRepository.recompute(stored.attendanceId());
    markMonthDirty(monthOf(stored.entry().getStartTime()));
    log.debug("Deleted work entry {} for employee {}", id, stored.entry().getEmployeeId());
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public TimeEntrySummary summary(UUID employeeId, String tag, Instant from, Instant to) {
    List<TimeEntry> entries = filteredEntries(employeeId, tag, from, to);
    Map<String, SummaryTotals> byTag = new HashMap<>();
    Map<String, SummaryTotals> byDay = new HashMap<>();
    double totalHours = 0;
    for (TimeEntry entry : entries) {
      double hours = hours(entry);
      totalHours += hours;
      byTag.computeIfAbsent(entry.getWorkTag(), ignored -> new SummaryTotals()).add(hours);
      String day = dateOf(entry.getStartTime()).toString();
      byDay.computeIfAbsent(day, ignored -> new SummaryTotals()).add(hours);
    }

    List<TimeEntrySummary.TimeEntryTagSummary> tagSummary =
        byTag.entrySet().stream()
            .sorted(
                Comparator.<Map.Entry<String, SummaryTotals>>comparingDouble(
                        entry -> entry.getValue().hours())
                    .reversed()
                    .thenComparing(Map.Entry::getKey))
            .map(
                entry ->
                    new TimeEntrySummary.TimeEntryTagSummary(
                        entry.getKey(), entry.getValue().count(), entry.getValue().hours()))
            .toList();
    List<TimeEntrySummary.TimeEntryDaySummary> daySummary =
        byDay.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(
                entry ->
                    new TimeEntrySummary.TimeEntryDaySummary(
                        entry.getKey(), entry.getValue().count(), entry.getValue().hours()))
            .toList();

    long employeeCount = entries.stream().map(TimeEntry::getEmployeeId).distinct().count();
    return new TimeEntrySummary(
        entries.size(),
        totalHours,
        employeeCount,
        byTag.size(),
        tagSummary,
        daySummary,
        monthlySummaries(employeeId, tag, from, to, entries));
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public TimeEntryMonthlySummary monthlySummary(
      UUID employeeId, String tag, YearMonth fromMonth, YearMonth toMonth) {
    List<MonthlyTimeEntryAggregate> aggregates =
        loadMonthlyAggregates(employeeId, tag, fromMonth, toMonth);
    List<TimeEntry> fallbackEntries = loadDirtyMonthEntries(employeeId, tag, fromMonth, toMonth);
    return new TimeEntryMonthlySummary(
        TimeEntryMonthlySummaryBuilder.build(aggregates, fallbackEntries, businessTime.zone()));
  }

  boolean tryAcquireMonthlyAggregationLock(long lockKey) {
    Boolean acquired =
        jdbc.getJdbcTemplate()
            .queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class, lockKey);
    return Boolean.TRUE.equals(acquired);
  }

  List<LocalDate> claimDirtyMonths() {
    return jdbc.query(
        "DELETE FROM employee_monthly_time_entry_aggregation_dirty_months "
            + "RETURNING entry_month",
        Map.of(),
        (result, row) -> result.getObject("entry_month", LocalDate.class));
  }

  void rebuildMonthlyAggregation(LocalDate entryMonth) {
    jdbc.update(
        "DELETE FROM employee_monthly_time_entry_aggregates WHERE entry_month = :entryMonth",
        Map.of("entryMonth", entryMonth));
    YearMonth month = YearMonth.from(entryMonth);
    jdbc.update(
        "INSERT INTO employee_monthly_time_entry_aggregates "
            + "(entry_month, employee_id, work_tag, entry_count, total_milliseconds, aggregated_at) "
            + "SELECT CAST(:entryMonth AS date), entry.employee_id, entry.work_tag, COUNT(*), "
            + "SUM(EXTRACT(EPOCH FROM (entry.end_time - entry.start_time)) * 1000)::bigint, now() "
            + "FROM employee_work_entries AS entry "
            + "WHERE entry.start_time >= :monthStart AND entry.start_time < :monthEnd "
            + "GROUP BY entry.employee_id, entry.work_tag",
        Map.of(
            "entryMonth", entryMonth,
            "monthStart", timestamp(businessTime.startOf(month)),
            "monthEnd", timestamp(businessTime.startOf(month.plusMonths(1)))));
  }

  private void insert(TimeEntry entry, UUID attendanceId) {
    jdbc.update(
        "INSERT INTO employee_work_entries "
            + "(id, attendance_id, employee_id, start_time, end_time, work_description, "
            + "work_tag, created_at, updated_at) "
            + "VALUES (:id, :attendanceId, :employeeId, :startTime, :endTime, "
            + ":workDescription, :workTag, :createdAt, :updatedAt)",
        entryParameters(entry, attendanceId));
  }

  private Map<String, Object> entryParameters(TimeEntry entry, UUID attendanceId) {
    return Map.of(
        "id", entry.getId(),
        "attendanceId", attendanceId,
        "employeeId", entry.getEmployeeId(),
        "startTime", timestamp(entry.getStartTime()),
        "endTime", timestamp(entry.getEndTime()),
        "workDescription", entry.getWorkDescription(),
        "workTag", entry.getWorkTag(),
        "createdAt", timestamp(entry.getCreatedAt()),
        "updatedAt", timestamp(entry.getUpdatedAt()));
  }

  private TimeEntryWithAttendance findForUpdate(UUID id) {
    List<TimeEntryWithAttendance> matches =
        jdbc.query(
            "SELECT entry.id, entry.employee_id, entry.start_time, entry.end_time, "
                + "entry.work_description, entry.work_tag, entry.created_at, entry.updated_at, "
                + "attendance.id AS attendance_id, attendance.attendance_date "
                + "FROM employee_work_entries AS entry "
                + "JOIN employee_attendance AS attendance ON attendance.id = entry.attendance_id "
                + "WHERE entry.id = :id FOR UPDATE OF entry",
            Map.of("id", id),
            (result, row) ->
                new TimeEntryWithAttendance(
                    toTimeEntry(result),
                    result.getObject("attendance_id", UUID.class),
                    result.getObject("attendance_date", LocalDate.class)));
    if (matches.isEmpty()) {
      throw new ApiException(ApiErrorCode.TIME_ENTRY_NOT_FOUND);
    }
    return matches.getFirst();
  }

  private void lockEmployee(UUID employeeId) {
    jdbc.queryForObject(
        "SELECT id FROM employees WHERE id = :employeeId FOR UPDATE",
        Map.of("employeeId", employeeId),
        UUID.class);
  }

  private void ensureNoOverlap(UUID employeeId, Instant start, Instant end, UUID exceptId) {
    StringBuilder sql =
        new StringBuilder(
            "SELECT EXISTS (SELECT 1 FROM employee_work_entries "
                + "WHERE employee_id = :employeeId AND start_time < :endTime "
                + "AND end_time > :startTime");
    Map<String, Object> parameters =
        new HashMap<>(
            Map.of(
                "employeeId", employeeId,
                "startTime", timestamp(start),
                "endTime", timestamp(end)));
    if (exceptId != null) {
      sql.append(" AND id <> :exceptId");
      parameters.put("exceptId", exceptId);
    }
    sql.append(")");
    Boolean overlaps = jdbc.queryForObject(sql.toString(), parameters, Boolean.class);
    if (Boolean.TRUE.equals(overlaps)) {
      throw new ApiException(ApiErrorCode.TIME_ENTRY_OVERLAP);
    }
  }

  /** Leave ranges may span weekends and holidays; only working days count as leave days. */
  private void ensureNotOnLeave(UUID employeeId, LocalDate date) {
    Boolean onLeave =
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM employee_leaves "
                + "WHERE employee_id = :employeeId AND approval_status = 'APPROVED' "
                + "AND start_date <= :date AND end_date >= :date)",
            Map.of("employeeId", employeeId, "date", date),
            Boolean.class);
    if (Boolean.TRUE.equals(onLeave) && !workCalendars.isDayOff(employeeId, date)) {
      throw new ApiException(ApiErrorCode.TIME_ENTRY_ON_LEAVE);
    }
  }

  /** Runs after the day is recalculated; throwing rolls back the whole change. */
  private void ensureDayLimit(UUID attendanceId) {
    Long worked =
        jdbc.queryForObject(
            "SELECT total_worked_milliseconds FROM employee_attendance WHERE id = :attendanceId",
            Map.of("attendanceId", attendanceId),
            Long.class);
    if (worked != null && worked > MILLISECONDS_PER_DAY) {
      throw new ApiException(ApiErrorCode.TIME_ENTRY_DAY_LIMIT);
    }
  }

  /** The PostgreSQL driver cannot bind {@link Instant}; it accepts {@link OffsetDateTime}. */
  static OffsetDateTime timestamp(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }

  private List<TimeEntrySummary.TimeEntryMonthSummary> monthlySummaries(
      UUID employeeId, String tag, Instant from, Instant to, List<TimeEntry> entries) {
    YearMonth firstMonth = monthOf(from);
    YearMonth lastMonth = monthOf(to.minusNanos(1));
    boolean fullMonthRange =
        from.equals(businessTime.startOf(firstMonth))
            && to.equals(businessTime.startOf(lastMonth.plusMonths(1)));

    List<MonthlyTimeEntryAggregate> aggregates =
        fullMonthRange ? loadMonthlyAggregates(employeeId, tag, firstMonth, lastMonth) : List.of();
    Set<YearMonth> aggregatedMonths = new HashSet<>();
    aggregates.forEach(aggregate -> aggregatedMonths.add(YearMonth.from(aggregate.entryMonth())));
    List<TimeEntry> fallbackEntries =
        entries.stream()
            .filter(entry -> !aggregatedMonths.contains(monthOf(entry.getStartTime())))
            .toList();
    return TimeEntryMonthlySummaryBuilder.build(aggregates, fallbackEntries, businessTime.zone());
  }

  private List<MonthlyTimeEntryAggregate> loadMonthlyAggregates(
      UUID employeeId, String tag, YearMonth fromMonth, YearMonth toMonth) {
    StringBuilder sql =
        new StringBuilder(
            "SELECT aggregate.entry_month, aggregate.employee_id, aggregate.work_tag, "
                + "aggregate.entry_count, aggregate.total_milliseconds "
                + "FROM employee_monthly_time_entry_aggregates AS aggregate "
                + "WHERE aggregate.entry_month >= :fromMonth "
                + "AND aggregate.entry_month <= :toMonth "
                + "AND NOT EXISTS (SELECT 1 "
                + "FROM employee_monthly_time_entry_aggregation_dirty_months AS dirty "
                + "WHERE dirty.entry_month = aggregate.entry_month)");
    Map<String, Object> parameters =
        new HashMap<>(
            Map.of(
                "fromMonth", fromMonth.atDay(1),
                "toMonth", toMonth.atDay(1)));
    if (employeeId != null) {
      sql.append(" AND aggregate.employee_id = :employeeId");
      parameters.put("employeeId", employeeId);
    }
    if (tag != null && !tag.isBlank()) {
      sql.append(" AND aggregate.work_tag = :tag");
      parameters.put("tag", tag);
    }
    sql.append(" ORDER BY aggregate.entry_month, aggregate.employee_id, aggregate.work_tag");
    return jdbc.query(
        sql.toString(),
        parameters,
        (result, row) ->
            new MonthlyTimeEntryAggregate(
                result.getObject("entry_month", LocalDate.class),
                result.getObject("employee_id", UUID.class),
                result.getString("work_tag"),
                result.getLong("entry_count"),
                result.getLong("total_milliseconds")));
  }

  private List<TimeEntry> loadDirtyMonthEntries(
      UUID employeeId, String tag, YearMonth fromMonth, YearMonth toMonth) {
    StringBuilder sql =
        new StringBuilder(
            "SELECT entry.id, entry.employee_id, entry.start_time, entry.end_time, "
                + "entry.work_description, entry.work_tag, entry.created_at, entry.updated_at "
                + "FROM employee_work_entries AS entry "
                + "JOIN employee_monthly_time_entry_aggregation_dirty_months AS dirty "
                + "ON dirty.entry_month = date_trunc('month', entry.start_time AT TIME ZONE :zone)::date "
                + "WHERE dirty.entry_month >= :fromMonth AND dirty.entry_month <= :toMonth");
    Map<String, Object> parameters =
        new HashMap<>(
            Map.of(
                "fromMonth", fromMonth.atDay(1),
                "toMonth", toMonth.atDay(1),
                "zone", businessTime.zone().getId()));
    if (employeeId != null) {
      sql.append(" AND entry.employee_id = :employeeId");
      parameters.put("employeeId", employeeId);
    }
    if (tag != null && !tag.isBlank()) {
      sql.append(" AND entry.work_tag = :tag");
      parameters.put("tag", tag);
    }
    sql.append(" ORDER BY entry.start_time, entry.id");
    return jdbc.query(sql.toString(), parameters, (result, row) -> toTimeEntry(result));
  }

  private List<TimeEntry> filteredEntries(UUID employeeId, String tag, Instant from, Instant to) {
    Filter filter = filter(employeeId, tag, from, to);
    return jdbc.query(
        "SELECT entry.id, entry.employee_id, entry.start_time, entry.end_time, "
            + "entry.work_description, entry.work_tag, entry.created_at, entry.updated_at "
            + "FROM employee_work_entries AS entry "
            + filter.sql()
            + " ORDER BY entry.start_time DESC, entry.id DESC",
        filter.parameters(),
        (result, row) -> toTimeEntry(result));
  }

  private Filter filter(UUID employeeId, String tag, Instant from, Instant to) {
    StringBuilder sql = new StringBuilder("WHERE 1 = 1");
    Map<String, Object> parameters = new HashMap<>();
    if (employeeId != null) {
      sql.append(" AND entry.employee_id = :employeeId");
      parameters.put("employeeId", employeeId);
    }
    if (tag != null && !tag.isBlank()) {
      sql.append(" AND entry.work_tag = :tag");
      parameters.put("tag", tag);
    }
    if (from != null) {
      sql.append(" AND entry.start_time >= :from");
      parameters.put("from", timestamp(from));
    }
    if (to != null) {
      sql.append(" AND entry.start_time < :to");
      parameters.put("to", timestamp(to));
    }
    return new Filter(sql.toString(), parameters);
  }

  private TimeEntry toTimeEntry(ResultSet result) throws SQLException {
    return new TimeEntry(
        result.getObject("id", UUID.class),
        result.getObject("employee_id", UUID.class),
        result.getTimestamp("start_time").toInstant(),
        result.getTimestamp("end_time").toInstant(),
        result.getString("work_description"),
        result.getString("work_tag"),
        result.getTimestamp("created_at").toInstant(),
        result.getTimestamp("updated_at").toInstant());
  }

  private void markMonthDirty(YearMonth month) {
    jdbc.update(
        "INSERT INTO employee_monthly_time_entry_aggregation_dirty_months (entry_month) "
            + "VALUES (:entryMonth) "
            + "ON CONFLICT (entry_month) DO UPDATE SET requested_at = now()",
        Map.of("entryMonth", month.atDay(1)));
  }

  private static double hours(TimeEntry entry) {
    return (entry.getEndTime().toEpochMilli() - entry.getStartTime().toEpochMilli())
        / MILLISECONDS_PER_HOUR;
  }

  private LocalDate dateOf(Instant instant) {
    return businessTime.dateOf(instant);
  }

  private YearMonth monthOf(Instant instant) {
    return businessTime.monthOf(instant);
  }

  private record Filter(String sql, Map<String, Object> parameters) {}

  private record TimeEntryWithAttendance(
      TimeEntry entry, UUID attendanceId, LocalDate attendanceDate) {}

  private static final class SummaryTotals {

    private long count;

    private double hours;

    private void add(double durationHours) {
      count++;
      hours += durationHours;
    }

    private long count() {
      return count;
    }

    private double hours() {
      return hours;
    }
  }
}
