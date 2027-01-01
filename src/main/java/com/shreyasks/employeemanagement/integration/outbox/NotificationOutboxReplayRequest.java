package com.shreyasks.employeemanagement.integration.outbox;

import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.MAX_REPLAY_REASON_LENGTH;
import static com.shreyasks.employeemanagement.integration.outbox.NotificationOutboxConstants.MIN_REPLAY_REASON_LENGTH;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotificationOutboxReplayRequest {

  @NotBlank
  @Size(min = MIN_REPLAY_REASON_LENGTH, max = MAX_REPLAY_REASON_LENGTH)
  private String reason;
}
