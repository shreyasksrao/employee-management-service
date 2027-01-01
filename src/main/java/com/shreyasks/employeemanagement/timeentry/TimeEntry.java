package com.shreyasks.employeemanagement.timeentry;

import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TimeEntry {

  private UUID id;

  private UUID employeeId;

  private Instant startTime;

  private Instant endTime;

  private String workDescription;

  private String workTag;

  private Instant createdAt;

  private Instant updatedAt;
}
