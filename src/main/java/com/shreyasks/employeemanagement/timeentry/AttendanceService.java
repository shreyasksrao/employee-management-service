package com.shreyasks.employeemanagement.timeentry;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AttendanceService {

  private final AttendanceRepository repository;

  @Transactional(readOnly = true)
  public AttendanceResponse list(UUID employeeId, LocalDate from, LocalDate to) {
    if (from == null || to == null) {
      throw DomainErrors.invalidQuery("from and to attendance dates are required.");
    }
    if (to.isBefore(from)) {
      throw DomainErrors.invalidQuery("to must be the same as or after from.");
    }
    List<AttendanceRecord> records = repository.list(employeeId, from, to);
    log.debug(
        "attendance_list_completed employeeId={} records={} from={} to={}",
        employeeId,
        records.size(),
        from,
        to);
    return new AttendanceResponse(records);
  }
}
