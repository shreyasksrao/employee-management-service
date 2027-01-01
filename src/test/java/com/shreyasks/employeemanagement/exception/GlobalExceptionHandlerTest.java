package com.shreyasks.employeemanagement.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

class GlobalExceptionHandlerTest {

  private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

  @Test
  void returnsCatalogCodeStatusAndStableErrorEnvelope() {
    var response = handler.api(new ApiException(ApiErrorCode.TIME_ENTRY_OVERLAP));

    assertThat(response.getStatusCode().value()).isEqualTo(409);
    assertThat(response.getBody().error())
        .isEqualTo(
            new ApiErrorResponse.Error(
                "time_entry_overlap",
                "Work entries for one employee cannot overlap.",
                "Work entries for one employee cannot overlap.",
                java.util.List.of()));
  }

  @Test
  void validationErrorsIncludeFieldMessagesButNeverRejectedValues() {
    var binding = new BeanPropertyBindingResult(new Object(), "request");
    binding.addError(
        new FieldError("request", "email", "private-value@example.com", false, null, null, "must be valid"));
    var exception = new MethodArgumentNotValidException(null, binding);

    var response = handler.validation(exception);

    assertThat(response.getStatusCode().value()).isEqualTo(400);
    assertThat(response.getBody().error().code()).isEqualTo("validation_failed");
    assertThat(response.getBody().error().details()).containsExactly("email: must be valid");
    assertThat(response.getBody().error().details())
        .doesNotContain("private-value@example.com");
  }

  @Test
  void allCatalogCodesAreUniqueAndHavePublicDescriptions() {
    var codes = java.util.Arrays.stream(ApiErrorCode.values()).map(ApiErrorCode::code).toList();

    assertThat(codes).doesNotHaveDuplicates();
    assertThat(ApiErrorCode.values()).allSatisfy(error -> {
      assertThat(error.description()).isNotBlank();
      assertThat(error.status()).isBetween(400, 599);
    });
  }
}
