package com.shreyasks.employeemanagement.timeentry;

import com.shreyasks.employeemanagement.configuration.PlatformConfiguration;
import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.worktag.WorkTagService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class TimeEntryService {

  private final TimeEntryRepository repository;

  private final EmployeeRepository employeeRepository;

  private final WorkTagService workTagService;

  private final PlatformConfiguration configuration;

  private final Clock clock;

  /** Tolerates small clock differences between the browser and this service. */
  private static final Duration CLOCK_TOLERANCE = Duration.ofMinutes(5);

  public TimeEntry create(UUID employeeId, TimeEntryRequest request) {
    ensureEmployee(employeeId);
    TimeEntry created = repository.create(employeeId, normalize(request));
    log.info("time_entry_created entryId={} employeeId={}", created.getId(), employeeId);
    return created;
  }

  public TimeEntryPage list(
      UUID employeeId, String tag, Instant from, Instant to, int limit, int offset) {
    int effective =
        limit <= 0 || limit > configuration.getPagination().getMaxPageSize()
            ? configuration.getPagination().getDefaultPageSize()
            : limit;
    TimeEntryPage page =
        repository.list(employeeId, normalizeTag(tag), from, to, effective, offset);
    log.debug(
        "time_entry_list_completed employeeId={} returned={} total={} limit={} offset={}",
        employeeId,
        page.timeEntries().size(),
        page.pagination().total(),
        effective,
        offset);
    return page;
  }

  public TimeEntry update(UUID id, TimeEntryRequest request) {
    TimeEntry updated = repository.update(id, normalize(request));
    log.info("time_entry_updated entryId={} employeeId={}", id, updated.getEmployeeId());
    return updated;
  }

  public void delete(UUID id) {
    repository.delete(id);
    log.info("time_entry_deleted entryId={}", id);
  }

  public TimeEntrySummary summary(UUID employeeId, String tag, Instant from, Instant to) {
    if (from == null || to == null) {
      throw DomainErrors.invalidQuery("from and to are required for a time entry summary.");
    }
    if (!to.isAfter(from)) {
      throw DomainErrors.invalidQuery("to must be after from");
    }
    TimeEntrySummary summary = repository.summary(employeeId, normalizeTag(tag), from, to);
    log.debug(
        "time_entry_summary_completed employeeId={} entries={} tags={} from={} to={}",
        employeeId,
        summary.entryCount(),
        summary.tagCount(),
        from,
        to);
    return summary;
  }

  public TimeEntryMonthlySummary monthlySummary(
      UUID employeeId, String tag, YearMonth fromMonth, YearMonth toMonth) {
    if (toMonth.isBefore(fromMonth)) {
      throw DomainErrors.invalidQuery("toMonth must be the same as or after fromMonth.");
    }
    TimeEntryMonthlySummary summary =
        repository.monthlySummary(employeeId, normalizeTag(tag), fromMonth, toMonth);
    log.debug(
        "time_entry_monthly_summary_completed employeeId={} months={} fromMonth={} toMonth={}",
        employeeId,
        summary.byMonth().size(),
        fromMonth,
        toMonth);
    return summary;
  }

  public Instant parse(String value) {
    try {
      return Instant.parse(value.trim());
    } catch (DateTimeParseException | NullPointerException error) {
      throw DomainErrors.invalidQuery("Time values must use RFC3339 format.");
    }
  }

  private TimeEntry normalize(TimeEntryRequest request) {
    Instant start = parse(request.startTime());
    Instant end = parse(request.endTime());
    if (!end.isAfter(start)) {
      throw DomainErrors.validation("endTime must be after startTime.");
    }
    if (end.isAfter(clock.instant().plus(CLOCK_TOLERANCE))) {
      throw DomainErrors.validation("Work that has not finished yet cannot be recorded.");
    }
    int maxHours = configuration.getTimeEntry().getMaxDurationHours();
    if (Duration.between(start, end).compareTo(Duration.ofHours(maxHours)) > 0) {
      throw DomainErrors.validation(
          "One work entry cannot be longer than " + maxHours + " hours.");
    }
    String description = request.workDescription().trim();
    String tag = normalizeTag(request.workTag());
    if (description.isBlank()) {
      throw DomainErrors.validation("workDescription is required.");
    }
    if (tag.isBlank()) {
      throw DomainErrors.validation("workTag is required.");
    }
    workTagService.ensureConfigured(tag);
    return new TimeEntry(null, null, start, end, description, tag, null, null);
  }

  private String normalizeTag(String tag) {
    return tag == null ? "" : tag.trim().toLowerCase();
  }

  private void ensureEmployee(UUID id) {
    if (!employeeRepository.exists(id)) {
      throw DomainErrors.employeeNotFound();
    }
  }
}
