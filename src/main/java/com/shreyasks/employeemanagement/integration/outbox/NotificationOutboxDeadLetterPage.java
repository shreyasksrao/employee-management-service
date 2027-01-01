package com.shreyasks.employeemanagement.integration.outbox;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotificationOutboxDeadLetterPage {

  private List<NotificationOutboxRepository.DeadLetter> messages;
  private int offset;
  private int limit;
  private long total;
}
