package com.shreyasks.employeemanagement.worktag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Work tags, as uploaded from a JSON file. A tag without a description keeps its current one. */
public record WorkTagImportRequest(
    @NotEmpty @Size(max = 500) List<@NotNull @Valid WorkTagRequest> workTags) {}
