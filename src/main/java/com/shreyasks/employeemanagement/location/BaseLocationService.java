package com.shreyasks.employeemanagement.location;

import com.shreyasks.employeemanagement.employee.EmployeeRepository;
import com.shreyasks.employeemanagement.employee.EmployeeService;
import com.shreyasks.employeemanagement.exception.DomainErrors;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class BaseLocationService {

  private final BaseLocationRepository repository;
  private final LocationRepository locations;
  private final EmployeeRepository employees;
  private final EmployeeService employeeService;

  public List<BaseLocation> list(UUID employeeId) {
    if (!employees.exists(employeeId)) throw DomainErrors.employeeNotFound();
    return repository.list(employeeId);
  }

  @Transactional
  public List<BaseLocation> replace(
      UUID employeeId, BaseLocationsRequest request, String actorSubject, String requestId) {
    if (!employees.exists(employeeId)) throw DomainErrors.employeeNotFound();
    Set<LocalDate> dates = new HashSet<>();
    for (BaseLocationsRequest.Entry entry : request.baseLocations()) {
      int year = entry.effectiveFrom().getYear();
      if (year < 1900 || year > 2100) {
        throw DomainErrors.validation("effectiveFrom must be between 1900 and 2100.");
      }
      if (!dates.add(entry.effectiveFrom())) {
        throw DomainErrors.validation("Only one base location can start on " + entry.effectiveFrom() + ".");
      }
      if (!locations.exists(entry.locationId())) {
        throw DomainErrors.validation("locationId does not name a location.");
      }
    }
    repository.clear(employeeId);
    request
        .baseLocations()
        .forEach(entry -> repository.add(employeeId, entry.locationId(), entry.effectiveFrom()));
    employeeService.auditBaseLocationChange(employeeId, request.reason(), actorSubject, requestId);
    log.info(
        "employee_base_locations_replaced employeeId={} count={}",
        employeeId,
        request.baseLocations().size());
    return repository.list(employeeId);
  }
}
