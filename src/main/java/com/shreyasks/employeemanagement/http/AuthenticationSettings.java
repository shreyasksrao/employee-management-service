package com.shreyasks.employeemanagement.http;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** How callers prove who they are. Never exposed by the public configuration endpoint. */
@ConfigurationProperties("employee.auth")
record AuthenticationSettings(@DefaultValue("gateway") Mode mode, @DefaultValue Jwt jwt) {

  enum Mode {
    /** A trusted gateway signs users in and passes their identity with the internal API key. */
    GATEWAY,
    /** Callers send an access token from an OpenID Connect provider. */
    JWT
  }

  /**
   * @param issuerUri the provider's issuer, exactly as it appears in the tokens
   * @param audience the value that marks a token as meant for this API
   * @param jwkSetUri where to fetch signing keys; discovered from the issuer when blank
   * @param subjectClaim the claim matched with an employee's linked identity
   * @param rolesClaim a claim name, or a dot-separated path to a nested claim
   * @param managerRole the provider's name for the manager role
   * @param adminRole the provider's name for the platform administrator role
   */
  record Jwt(
      @DefaultValue("") String issuerUri,
      @DefaultValue("") String audience,
      @DefaultValue("") String jwkSetUri,
      @DefaultValue("sub") String subjectClaim,
      @DefaultValue("roles") String rolesClaim,
      @DefaultValue("manager") String managerRole,
      @DefaultValue("platform_admin") String adminRole) {}
}
