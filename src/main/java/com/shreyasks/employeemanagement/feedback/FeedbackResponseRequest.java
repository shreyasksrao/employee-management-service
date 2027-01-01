package com.shreyasks.employeemanagement.feedback;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class FeedbackResponseRequest {

  @NotBlank
  @Size(max = 4000)
  private String message;
}
