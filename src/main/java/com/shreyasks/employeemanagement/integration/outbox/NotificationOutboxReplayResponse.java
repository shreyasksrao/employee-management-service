package com.shreyasks.employeemanagement.integration.outbox;

import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotificationOutboxReplayResponse {

  private UUID outboxId;
  private String status;
}
