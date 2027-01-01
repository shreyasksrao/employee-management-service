package com.shreyasks.employeemanagement.location;

import java.time.DayOfWeek;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class LocationService {

  private final LocationRepository repository;

  public List<Location> list() {
    return repository.list();
  }

  public Location create(LocationRequest request) {
    Location created =
        repository.create(
            CountryCodes.normalize(request.countryCode()),
            request.name().trim(),
            workingDays(request));
    log.info("location_created locationId={} country={}", created.id(), created.countryCode());
    return created;
  }

  public Location update(UUID id, LocationRequest request) {
    Location updated =
        repository.update(
            id,
            CountryCodes.normalize(request.countryCode()),
            request.name().trim(),
            workingDays(request));
    log.info("location_updated locationId={} country={}", id, updated.countryCode());
    return updated;
  }

  public void delete(UUID id) {
    repository.delete(id);
    log.info("location_deleted locationId={}", id);
  }

  private static List<DayOfWeek> workingDays(LocationRequest request) {
    return request.workingDays() == null
        ? null
        : request.workingDays().stream().distinct().sorted().toList();
  }
}
