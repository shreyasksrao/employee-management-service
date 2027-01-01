package com.shreyasks.employeemanagement.holiday;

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

/** Everyone reads holidays; changing them is for platform administrators (InternalApiKeyFilter). */
@RestController
@RequiredArgsConstructor
public class HolidayController {

  public static final String ADMIN_PATH = "/api/v1/admin/holidays";
  public static final String IMPORT_PATH = ADMIN_PATH + "/import";

  private final HolidayService service;

  @GetMapping({"/api/v1/holidays", ADMIN_PATH})
  public List<Holiday> list() {
    return service.list();
  }

  @PostMapping(ADMIN_PATH)
  @ResponseStatus(HttpStatus.CREATED)
  public Holiday create(@Valid @RequestBody HolidayRequest request) {
    return service.create(request);
  }

  @PostMapping(IMPORT_PATH)
  public HolidayImportResult importYear(@Valid @RequestBody HolidayImportRequest request) {
    return service.importYear(request);
  }

  @PutMapping(ADMIN_PATH + "/{id}")
  public Holiday update(@PathVariable UUID id, @Valid @RequestBody HolidayRequest request) {
    return service.update(id, request);
  }

  @DeleteMapping(ADMIN_PATH + "/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable UUID id) {
    service.delete(id);
  }
}
