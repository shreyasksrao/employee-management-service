package com.shreyasks.employeemanagement.timeentry;

import com.shreyasks.employeemanagement.configuration.BusinessTime;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class TimeEntryMonthlyAggregationService {

  private static final long ADVISORY_LOCK_KEY = 7_204_851_003_177L;

  private final TimeEntryRepository repository;

  private final Clock clock;

  private final BusinessTime businessTime;

  /** Returns false when another instance holds the lock and this run was skipped. */
  @Transactional
  public boolean aggregateDaily() {
    if (!repository.tryAcquireMonthlyAggregationLock(ADVISORY_LOCK_KEY)) {
      log.info("Skipping monthly time-entry aggregation; another service instance owns the job.");
      return false;
    }

    List<LocalDate> claimedMonths = repository.claimDirtyMonths();
    SortedSet<LocalDate> monthsToRefresh = new TreeSet<>(claimedMonths);
    monthsToRefresh.add(businessTime.monthOf(clock.instant()).atDay(1));
    for (LocalDate month : monthsToRefresh) {
      repository.rebuildMonthlyAggregation(month);
    }
    log.info("Refreshed monthly time-entry aggregates for {} month(s).", monthsToRefresh.size());
    return true;
  }
}
