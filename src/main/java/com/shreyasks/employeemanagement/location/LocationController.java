package com.shreyasks.employeemanagement.location;

import com.shreyasks.employeemanagement.http.EmployeeAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For platform administrators only (InternalApiKeyFilter). */
@RestController
@RequiredArgsConstructor
public class LocationController {

  public static final String ADMIN_PATH = "/api/v1/admin/locations";
  public static final String BASE_LOCATIONS_SEGMENT = "base-locations";
  private static final String BASE_LOCATIONS_PATH =
      "/api/v1/admin/employees/{employeeId}/" + BASE_LOCATIONS_SEGMENT;

  private final LocationService service;
  private final BaseLocationService baseLocations;

  @GetMapping(ADMIN_PATH)
  public List<Location> list() {
    return service.list();
  }

  @PostMapping(ADMIN_PATH)
  @ResponseStatus(HttpStatus.CREATED)
  public Location create(@Valid @RequestBody LocationRequest request) {
    return service.create(request);
  }

  @PutMapping(ADMIN_PATH + "/{id}")
  public Location update(@PathVariable UUID id, @Valid @RequestBody LocationRequest request) {
    return service.update(id, request);
  }

  @DeleteMapping(ADMIN_PATH + "/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable UUID id) {
    service.delete(id);
  }

  @GetMapping(BASE_LOCATIONS_PATH)
  public List<BaseLocation> baseLocations(@PathVariable UUID employeeId) {
    return baseLocations.list(employeeId);
  }

  @PutMapping(BASE_LOCATIONS_PATH)
  public List<BaseLocation> replaceBaseLocations(
      @PathVariable UUID employeeId,
      @Valid @RequestBody BaseLocationsRequest body,
      HttpServletRequest request) {
    return baseLocations.replace(
        employeeId,
        body,
        (String) request.getAttribute(EmployeeAccess.SUBJECT_ATTRIBUTE),
        request.getHeader("X-Request-ID"));
  }
}
