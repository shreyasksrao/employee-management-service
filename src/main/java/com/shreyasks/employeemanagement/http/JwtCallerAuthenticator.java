package com.shreyasks.employeemanagement.http;

import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoderInitializationException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtTypeValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.SupplierJwtDecoder;
import org.springframework.web.client.RestTemplate;

/** Accepts access tokens from one OpenID Connect provider. Gateway headers are ignored. */
@Slf4j
final class JwtCallerAuthenticator implements CallerAuthenticator {
  private static final Pattern BEARER =
      Pattern.compile("Bearer +([A-Za-z0-9\\-._~+/]+=*)", Pattern.CASE_INSENSITIVE);
  private static final int PROVIDER_TIMEOUT_MILLIS = 5_000;

  private final AuthenticationSettings.Jwt settings;
  private final JwtDecoder decoder;

  JwtCallerAuthenticator(AuthenticationSettings.Jwt settings) {
    this(settings, System::nanoTime);
  }

  /** For tests: with a controllable clock for the provider's cached answers. */
  JwtCallerAuthenticator(AuthenticationSettings.Jwt settings, LongSupplier nanoTime) {
    require(settings.issuerUri(), "issuer-uri", "EMPLOYEE_AUTH_JWT_ISSUER_URI");
    require(settings.audience(), "audience", "EMPLOYEE_AUTH_JWT_AUDIENCE");
    require(settings.subjectClaim(), "subject-claim", "EMPLOYEE_AUTH_JWT_SUBJECT_CLAIM");
    require(settings.rolesClaim(), "roles-claim", "EMPLOYEE_AUTH_JWT_ROLES_CLAIM");
    require(settings.managerRole(), "manager-role", "EMPLOYEE_AUTH_JWT_MANAGER_ROLE");
    require(settings.adminRole(), "admin-role", "EMPLOYEE_AUTH_JWT_ADMIN_ROLE");
    this.settings = settings;
    // Built on first use and retried after a failure, so the service can start before the provider.
    this.decoder = new SupplierJwtDecoder(() -> decoder(settings, nanoTime));
  }

  @Override
  public Caller authenticate(HttpServletRequest request) throws RejectedException {
    Jwt token;
    try {
      token = decoder.decode(bearerToken(request));
    } catch (BadJwtException invalid) {
      // The reason can quote the token, so neither the log nor the response includes it.
      throw new RejectedException(
          ApiErrorCode.UNAUTHORIZED,
          "The access token is invalid or has expired.",
          "Bearer error=\"invalid_token\"");
    } catch (JwtException | JwtDecoderInitializationException unavailable) {
      log.error(
          "identity_provider_unavailable issuer={} errorType={}",
          settings.issuerUri(),
          unavailable.getClass().getSimpleName());
      throw new RejectedException(
          ApiErrorCode.AUTHENTICATION_UNAVAILABLE,
          ApiErrorCode.AUTHENTICATION_UNAVAILABLE.description(),
          null);
    }
    if (!(token.getClaims().get(settings.subjectClaim()) instanceof String subject)
        || subject.isBlank()) {
      throw new RejectedException(
          ApiErrorCode.UNAUTHORIZED,
          "The access token does not identify a user.",
          "Bearer error=\"invalid_token\"");
    }
    return new Caller(subject, roles(token.getClaims()));
  }

  private static String bearerToken(HttpServletRequest request) throws RejectedException {
    List<String> headers = Collections.list(request.getHeaders(HttpHeaders.AUTHORIZATION));
    Matcher matcher = headers.size() == 1 ? BEARER.matcher(headers.getFirst()) : null;
    if (matcher == null || !matcher.matches()) {
      throw new RejectedException(
          ApiErrorCode.UNAUTHORIZED, "A bearer access token is required.", "Bearer");
    }
    return matcher.group(1);
  }

  /** Only the two configured names count, compared exactly; anything else grants nothing. */
  private List<String> roles(Map<String, Object> claims) {
    Object value = claims.get(settings.rolesClaim());
    if (value == null) {
      value = claims;
      for (String segment : settings.rolesClaim().split("\\.")) {
        value = value instanceof Map<?, ?> nested ? nested.get(segment) : null;
      }
    }
    Collection<?> granted = value instanceof Collection<?> many ? many : Collections.singleton(value);
    List<String> roles = new ArrayList<>();
    if (granted.contains(settings.managerRole())) roles.add(InternalApiKeyFilter.MANAGER_ROLE);
    if (granted.contains(settings.adminRole())) roles.add(InternalApiKeyFilter.ADMIN_ROLE);
    return roles;
  }

  private static JwtDecoder decoder(
      AuthenticationSettings.Jwt settings, LongSupplier nanoTime) {
    SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
    http.setConnectTimeout(PROVIDER_TIMEOUT_MILLIS);
    http.setReadTimeout(PROVIDER_TIMEOUT_MILLIS);
    RestTemplate provider = new RestTemplate(http);
    provider.getInterceptors().add(new ProviderResponseCache(nanoTime));
    var builder =
        settings.jwkSetUri().isBlank()
            ? NimbusJwtDecoder.withIssuerLocation(settings.issuerUri())
            : NimbusJwtDecoder.withJwkSetUri(settings.jwkSetUri()).discoverJwsAlgorithms();
    // The type is checked below, where the access-token type "at+jwt" is accepted as well.
    NimbusJwtDecoder decoder = builder.restOperations(provider).validateType(false).build();

    JwtTimestampValidator timestamps = new JwtTimestampValidator();
    timestamps.setAllowEmptyExpiryClaim(false);
    JwtTypeValidator type = new JwtTypeValidator("JWT", "at+jwt", "application/at+jwt");
    type.setAllowEmpty(true);
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            type,
            timestamps,
            new JwtIssuerValidator(settings.issuerUri()),
            new JwtAudienceValidator(settings.audience())));
    return decoder;
  }

  private static void require(String value, String property, String variable) {
    if (value.isBlank()) {
      throw new IllegalStateException(
          "employee.auth.jwt."
              + property
              + " ("
              + variable
              + ") is required when employee.auth.mode is jwt");
    }
  }
}
