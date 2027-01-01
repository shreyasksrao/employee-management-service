package com.shreyasks.employeemanagement.holiday;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.holiday.HolidayRepository.ImportOutcome;
import com.shreyasks.employeemanagement.location.CountryCodes;
import com.shreyasks.employeemanagement.location.LocationRepository;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class HolidayService {

  private final HolidayRepository repository;
  private final LocationRepository locations;

  public List<Holiday> list() {
    return repository.list();
  }

  public Holiday create(HolidayRequest request) {
    Holiday created = repository.create(date(request.date(), ""), request.name().trim(), region(request));
    log.info("holiday_created holidayId={} date={}", created.id(), created.date());
    return created;
  }

  /**
   * Adds one year's holidays for one region, all or none. A date the region already has takes the
   * name from the file; holidays the file does not mention stay.
   */
  @Transactional
  public HolidayImportResult importYear(HolidayImportRequest request) {
    int year = request.year();
    HolidayRegion region = region(request.countryCode(), request.locationId());
    // Sorted, so two imports at once lock the rows in the same order.
    Map<LocalDate, String> names = new TreeMap<>();
    for (int i = 0; i < request.holidays().size(); i++) {
      HolidayImportRequest.Entry holiday = request.holidays().get(i);
      LocalDate date = date(holiday.date(), "Holiday " + (i + 1) + ": ");
      if (date.getYear() != year) {
        throw DomainErrors.validation("Holiday " + (i + 1) + ": date is not in the file's year.");
      }
      if (names.put(date, holiday.name().trim()) != null) {
        throw DomainErrors.validation("Holiday " + (i + 1) + ": date appears more than once.");
      }
    }
    Map<ImportOutcome, Integer> counts = new EnumMap<>(ImportOutcome.class);
    names.forEach(
        (date, name) ->
            counts.merge(repository.addOrRename(date, name, region), 1, Integer::sum));
    HolidayImportResult result =
        new HolidayImportResult(
            year,
            counts.getOrDefault(ImportOutcome.ADDED, 0),
            counts.getOrDefault(ImportOutcome.RENAMED, 0),
            counts.getOrDefault(ImportOutcome.UNCHANGED, 0));
    log.info(
        "holidays_imported year={} added={} renamed={} unchanged={}",
        year, result.added(), result.renamed(), result.unchanged());
    return result;
  }

  public Holiday update(UUID id, HolidayRequest request) {
    Holiday updated =
        repository.update(id, date(request.date(), ""), request.name().trim(), region(request));
    log.info("holiday_updated holidayId={} date={}", id, updated.date());
    return updated;
  }

  public void delete(UUID id) {
    repository.delete(id);
    log.info("holiday_deleted holidayId={}", id);
  }

  private HolidayRegion region(HolidayRequest request) {
    return region(request.countryCode(), request.locationId());
  }

  private HolidayRegion region(String countryCode, UUID locationId) {
    if (locationId == null) {
      return new HolidayRegion(
          countryCode == null || countryCode.isBlank() ? null : CountryCodes.normalize(countryCode),
          null);
    }
    if (countryCode != null) {
      throw DomainErrors.validation("Give either countryCode or locationId, not both.");
    }
    if (!locations.exists(locationId)) {
      throw DomainErrors.validation("locationId does not name a location.");
    }
    return new HolidayRegion(null, locationId);
  }

  private static LocalDate date(String value, String prefix) {
    try {
      LocalDate date = LocalDate.parse(value.trim());
      if (date.getYear() >= 2000 && date.getYear() <= 2100) return date;
    } catch (DateTimeParseException ignored) {
      // Reported below.
    }
    throw DomainErrors.validation(prefix + "date must use YYYY-MM-DD format, between 2000 and 2100.");
  }
}
