package com.shreyasks.employeemanagement.timeentry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shreyasks.employeemanagement.configuration.TestBusinessTime;
import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.worktag.WorkTagService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TimeEntryServiceTest {

  @Test
  void normalizesTagAndAcceptsRfc3339Range() {
    UUID employeeId = UUID.randomUUID();
    TimeEntry created =
        service().create(
            employeeId,
            new TimeEntryRequest(
                "2026-01-01T09:00:00Z", "2026-01-01T17:00:00Z", "Work", " FEATURE "));
    assertThat(created.getWorkTag()).isEqualTo("feature");
    assertThat(created.getEndTime()).isAfter(created.getStartTime());
  }

  @Test
  void rejectsWorkThatHasNotFinishedYet() {
    assertThatThrownBy(() -> create("2026-01-02T11:00:00Z", "2026-01-02T12:06:00Z"))
        .hasMessageContaining("not finished yet");
    assertThat(create("2026-01-02T11:00:00Z", "2026-01-02T12:04:00Z")).isNotNull();
  }

  @Test
  void rejectsEntriesLongerThanTheConfiguredMaximum() {
    assertThatThrownBy(() -> create("2026-01-01T01:00:00Z", "2026-01-01T17:01:00Z"))
        .hasMessageContaining("16 hours");
    assertThat(create("2026-01-01T01:00:00Z", "2026-01-01T17:00:00Z")).isNotNull();
  }

  private static TimeEntry create(String start, String end) {
    return service().create(UUID.randomUUID(), new TimeEntryRequest(start, end, "Work", "feature"));
  }

  private static TimeEntryService service() {
    return new TimeEntryService(
        new StubTimeEntryRepository(),
        new ExistingEmployeeRepository(),
        new ConfiguredWorkTagService(),
        TimeEntryTestConfiguration.india(),
        Clock.fixed(Instant.parse("2026-01-02T12:00:00Z"), ZoneOffset.UTC));
  }

  private static final class ConfiguredWorkTagService extends WorkTagService {

    private ConfiguredWorkTagService() {
      super(null);
    }

    @Override
    public void ensureConfigured(String name) {}
  }

  private static final class StubTimeEntryRepository extends TimeEntryRepository {
    private StubTimeEntryRepository() {
      super(null, null, null, null);
    }

    @Override
    public TimeEntry create(UUID employeeId, TimeEntry value) {
      return value;
    }
  }

  private static final class ExistingEmployeeRepository extends EmployeeRepository {
    private ExistingEmployeeRepository() {
      super(null, null, TestBusinessTime.india());
    }

    @Override
    public boolean exists(UUID id) {
      return true;
    }
  }
}
