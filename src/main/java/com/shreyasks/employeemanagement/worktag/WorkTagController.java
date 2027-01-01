package com.shreyasks.employeemanagement.worktag;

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

/** Everyone reads tags; changing them is for platform administrators (see InternalApiKeyFilter). */
@RestController
@RequiredArgsConstructor
public class WorkTagController {

  public static final String ADMIN_PATH = "/api/v1/admin/work-tags";
  public static final String IMPORT_PATH = ADMIN_PATH + "/import";

  private final WorkTagService service;

  @GetMapping({"/api/v1/work-tags", ADMIN_PATH})
  public List<WorkTag> list() {
    return service.list();
  }

  @PostMapping(ADMIN_PATH)
  @ResponseStatus(HttpStatus.CREATED)
  public WorkTag create(@Valid @RequestBody WorkTagRequest request) {
    return service.create(request);
  }

  @PostMapping(IMPORT_PATH)
  public WorkTagImportResult importTags(@Valid @RequestBody WorkTagImportRequest request) {
    return service.importTags(request);
  }

  @PutMapping(ADMIN_PATH + "/{id}")
  public WorkTag update(@PathVariable UUID id, @Valid @RequestBody WorkTagRequest request) {
    return service.update(id, request);
  }

  @DeleteMapping(ADMIN_PATH + "/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable UUID id) {
    service.delete(id);
  }
}
