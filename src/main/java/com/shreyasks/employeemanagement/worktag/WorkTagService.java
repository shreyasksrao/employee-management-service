package com.shreyasks.employeemanagement.worktag;

import com.shreyasks.employeemanagement.exception.DomainErrors;
import com.shreyasks.employeemanagement.worktag.WorkTagRepository.ImportOutcome;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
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
public class WorkTagService {

  private final WorkTagRepository repository;

  public List<WorkTag> list() {
    List<WorkTag> tags = repository.list();
    log.debug("work_tag_list_completed count={}", tags.size());
    return tags;
  }

  public WorkTag create(WorkTagRequest request) {
    WorkTag value = normalize(request);
    WorkTag created = repository.create(value);
    log.info("work_tag_created workTagId={}", created.getId());
    return created;
  }

  /**
   * Adds the file's tags, all or none. A tag already in the list takes the file's description, if it
   * has one; tags the file does not mention stay.
   */
  @Transactional
  public WorkTagImportResult importTags(WorkTagImportRequest request) {
    // Sorted, so two imports at once lock the rows in the same order.
    Map<String, WorkTagRequest> tags = new TreeMap<>();
    for (int i = 0; i < request.workTags().size(); i++) {
      WorkTagRequest tag = request.workTags().get(i);
      if (tags.put(normalize(tag).getName(), tag) != null) {
        throw DomainErrors.validation("Work tag " + (i + 1) + ": name appears more than once.");
      }
    }
    Map<ImportOutcome, Integer> counts = new EnumMap<>(ImportOutcome.class);
    tags.forEach(
        (name, tag) -> {
          String description = tag.description() == null ? null : tag.description().trim();
          counts.merge(repository.addOrDescribe(name, description), 1, Integer::sum);
        });
    WorkTagImportResult result =
        new WorkTagImportResult(
            counts.getOrDefault(ImportOutcome.ADDED, 0),
            counts.getOrDefault(ImportOutcome.UPDATED, 0),
            counts.getOrDefault(ImportOutcome.UNCHANGED, 0));
    log.info(
        "work_tags_imported added={} updated={} unchanged={}",
        result.added(), result.updated(), result.unchanged());
    return result;
  }

  public WorkTag update(UUID id, WorkTagRequest request) {
    WorkTag value = normalize(request);
    WorkTag updated = repository.update(id, value);
    log.info("work_tag_updated workTagId={}", id);
    return updated;
  }

  public void delete(UUID id) {
    repository.delete(id);
    log.info("work_tag_deleted workTagId={}", id);
  }

  public void ensureConfigured(String name) {
    if (!repository.existsByName(name)) {
      throw DomainErrors.validation("workTag must be configured before it can be used.");
    }
  }

  private WorkTag normalize(WorkTagRequest request) {
    String name = request.name().trim().toLowerCase(Locale.ROOT);
    String description = request.description() == null ? "" : request.description().trim();
    if (name.isBlank()) {
      throw DomainErrors.validation("name is required.");
    }
    return new WorkTag(null, name, description, null, null);
  }
}
