package com.shreyasks.employeemanagement.timeentry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shreyasks.employeemanagement.exception.ApiException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AttendanceServiceTest {

  @Test
  void returnsDerivedAttendanceForTheRequestedEmployeeAndDates() {
    UUID employeeId = UUID.randomUUID();
    AttendanceRecord record =
        new AttendanceRecord(
            UUID.randomUUID(),
            employeeId,
            LocalDate.parse("2026-11-04"),
            java.time.Instant.parse("2026-11-04T09:00:00Z"),
            java.time.Instant.parse("2026-11-04T17:00:00Z"),
            7.5,
            2,
            "WORK_ENTRY_DERIVED",
            java.time.Instant.parse("2026-11-04T09:00:00Z"),
            java.time.Instant.parse("2026-11-04T17:00:00Z"));
    AttendanceService service = new AttendanceService(new StubAttendanceRepository(List.of(record)));

    AttendanceResponse response =
        service.list(
            employeeId, LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-30"));

    assertThat(response.attendanceRecords()).containsExactly(record);
  }

  @Test
  void rejectsAnInvertedDateRange() {
    AttendanceService service = new AttendanceService(new StubAttendanceRepository(List.of()));

    assertThatThrownBy(
            () ->
                service.list(
                    null, LocalDate.parse("2026-11-05"), LocalDate.parse("2026-11-04")))
        .isInstanceOf(ApiException.class);
  }

  private static final class StubAttendanceRepository extends AttendanceRepository {

    private final List<AttendanceRecord> records;

    private StubAttendanceRepository(List<AttendanceRecord> records) {
      super(null);
      this.records = records;
    }

    @Override
    List<AttendanceRecord> list(UUID employeeId, LocalDate from, LocalDate to) {
      return records;
    }
  }
}
