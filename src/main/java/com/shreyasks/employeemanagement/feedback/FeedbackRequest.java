package com.shreyasks.employeemanagement.feedback;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.Data;

@Data
public class FeedbackRequest {

  @NotBlank
  @Size(max = 48)
  private String category;

  @NotBlank
  @Size(max = 160)
  private String subject;

  @NotBlank
  @Size(max = 2000)
  private String prompt;

  @NotEmpty
  @Size(max = 100)
  private List<@NotNull UUID> reviewerIds;
}
