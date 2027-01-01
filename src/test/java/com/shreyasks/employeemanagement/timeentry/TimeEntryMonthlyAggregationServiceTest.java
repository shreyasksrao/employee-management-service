package com.shreyasks.employeemanagement.timeentry;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class TimeEntryMonthlyAggregationServiceTest {

  private static final long LOCK_KEY = 7_204_851_003_177L;

  @Test
  void skipsTheRunWhenAnotherInstanceOwnsTheDatabaseLock() {
    StubTimeEntryRepository repository = new StubTimeEntryRepository(false, List.of());
    TimeEntryMonthlyAggregationService service =
        new TimeEntryMonthlyAggregationService(
            repository, fixedClock(), TimeEntryTestConfiguration.indiaTime());

    assertThat(service.aggregateDaily()).isFalse();

    assertThat(repository.claimed).isFalse();
    assertThat(repository.refreshedMonths).isEmpty();
  }

  @Test
  void refreshesDirtyMonthsAndTheCurrentLocalMonthInOrder() {
    StubTimeEntryRepository repository =
        new StubTimeEntryRepository(
            true, List.of(LocalDate.parse("2026-03-01"), LocalDate.parse("2025-12-01")));
    TimeEntryMonthlyAggregationService service =
        new TimeEntryMonthlyAggregationService(
            repository, fixedClock(), TimeEntryTestConfiguration.indiaTime());

    assertThat(service.aggregateDaily()).isTrue();

    assertThat(repository.refreshedMonths)
        .containsExactly(
            LocalDate.parse("2025-12-01"),
            LocalDate.parse("2026-03-01"),
            LocalDate.parse("2026-11-01"));
  }

  private static Clock fixedClock() {
    // Already 1 November in India.
    return Clock.fixed(Instant.parse("2026-10-31T19:00:00Z"), ZoneOffset.UTC);
  }

  private static final class StubTimeEntryRepository extends TimeEntryRepository {

    private final boolean lockAcquired;

    private final List<LocalDate> dirtyMonths;

    private final List<LocalDate> refreshedMonths = new ArrayList<>();

    private boolean claimed;

    private StubTimeEntryRepository(boolean lockAcquired, List<LocalDate> dirtyMonths) {
      super(null, null, null, null);
      this.lockAcquired = lockAcquired;
      this.dirtyMonths = dirtyMonths;
    }

    @Override
    boolean tryAcquireMonthlyAggregationLock(long lockKey) {
      assertThat(lockKey).isEqualTo(LOCK_KEY);
      return lockAcquired;
    }

    @Override
    List<LocalDate> claimDirtyMonths() {
      claimed = true;
      return dirtyMonths;
    }

    @Override
    void rebuildMonthlyAggregation(LocalDate entryMonth) {
      refreshedMonths.add(entryMonth);
    }
  }
}
