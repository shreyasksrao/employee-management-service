package com.shreyasks.employeemanagement.worktag;

import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class WorkTag {

  private UUID id;

  private String name;

  private String description;

  private Instant createdAt;

  private Instant updatedAt;
}
