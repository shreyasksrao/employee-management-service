package com.shreyasks.employeemanagement.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.shreyasks.employeemanagement.exception.ApiErrorCode;
import com.shreyasks.employeemanagement.http.CallerAuthenticator.RejectedException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class JwtCallerAuthenticatorTest {
  private final TestIdentityProvider provider = new TestIdentityProvider();
  private final JwtCallerAuthenticator authenticator = authenticator("roles");

  @AfterEach
  void stop() {
    provider.close();
  }

  @Test
  void acceptsAValidTokenWithoutGrantingRoles() throws Exception {
    Caller caller = authenticate(provider.token(provider.claims("user-1")));

    assertThat(caller).isEqualTo(new Caller("user-1", List.of()));
  }

  @Test
  void mapsOnlyTheConfiguredRoleNamesExactly() throws Exception {
    assertThat(roles("roles", "roles", List.of("staff", "manager", "platform_admin")))
        .containsExactly("manager", "platform_admin");
    assertThat(roles("roles", "roles", "manager")).containsExactly("manager");
    assertThat(roles("roles", "roles", List.of("Manager", "ROLE_platform_admin", " manager")))
        .isEmpty();
    assertThat(roles("roles", "roles", "manager,platform_admin")).isEmpty();
    assertThat(roles("roles", "roles", Map.of("platform_admin", true))).isEmpty();
    assertThat(roles("roles", "groups", List.of("platform_admin"))).isEmpty();

    var renamed =
        new JwtCallerAuthenticator(
            new AuthenticationSettings.Jwt(
                provider.issuer(), TestIdentityProvider.AUDIENCE, "", "sub", "groups", "HR Leads",
                "HR Admins"));
    var token =
        provider.token(
            provider.claims("u").claim("groups", List.of("HR Admins", "manager")));
    assertThat(renamed.authenticate(bearer(token)).roles()).containsExactly("platform_admin");
  }

  @Test
  void readsRolesFromNestedAndNamespacedClaims() throws Exception {
    assertThat(
            roles(
                "resource_access.employee-api.roles",
                "resource_access",
                Map.of(
                    "employee-api", Map.of("roles", List.of("manager")),
                    "other-api", Map.of("roles", List.of("platform_admin")))))
        .containsExactly("manager");
    assertThat(roles("https://example.com/roles", "https://example.com/roles", List.of("manager")))
        .containsExactly("manager");
    assertThat(roles("realm_access.roles", "realm_access", "not an object")).isEmpty();
  }

  @Test
  void canIdentifyTheUserByAnotherClaim() throws Exception {
    var byUid = withSettings("", "uid");
    var token = provider.claims("name@example.com").claim("uid", "00u1");
    assertThat(byUid.authenticate(bearer(provider.token(token))).subject()).isEqualTo("00u1");

    rejected(byUid, bearer(provider.token(provider.claims("name@example.com"))));
    rejected(byUid, bearer(provider.token(provider.claims("x").claim("uid", List.of("00u1")))));
  }

  @Test
  void usesAnExplicitKeyAddressWithoutDiscovery() throws Exception {
    var explicit = withSettings(provider.issuer() + "/keys", "sub");
    assertThat(explicit.authenticate(bearer(provider.token(provider.claims("u")))).subject())
        .isEqualTo("u");
    rejected(explicit, bearer(provider.token(provider.claims("u").issuer("https://evil.example"))));
  }

  @Test
  void rejectsTokensMeantForSomeoneElseOrFromSomewhereElse() {
    rejected(provider.claims("u").issuer("https://evil.example"));
    rejected(provider.claims("u").issuer(null));
    rejected(provider.claims("u").audience("other-api"));
    rejected(provider.claims("u").audience((String) null));
  }

  @Test
  void rejectsExpiredNotYetValidAndNeverExpiringTokens() {
    rejected(provider.claims("u").expirationTime(Date.from(Instant.now().minusSeconds(120))));
    rejected(provider.claims("u").notBeforeTime(Date.from(Instant.now().plusSeconds(120))));
    rejected(provider.claims("u").expirationTime(null));
  }

  @Test
  void rejectsTokensWithoutASubject() {
    rejected(provider.claims(null));
    rejected(provider.claims(" "));
  }

  @Test
  void rejectsForgedSignatures() throws Exception {
    JWTClaimsSet claims = provider.claims("u").claim("roles", List.of("platform_admin")).build();

    // Another key that claims to be the provider's key.
    rejected(
        authenticator,
        bearer(TestIdentityProvider.sign(claims, TestIdentityProvider.newKey(), "JWT")));
    // No signature at all.
    rejected(authenticator, bearer(new PlainJWT(claims).serialize()));
    // The public key misused as a shared secret.
    SignedJWT confused =
        new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("signing").build(), claims);
    confused.sign(new MACSigner(provider.key.toRSAPublicKey().getEncoded()));
    rejected(authenticator, bearer(confused.serialize()));
    // A genuine token whose payload was swapped.
    String[] genuine = provider.token(provider.claims("u")).split("\\.");
    String payload = new PlainJWT(claims).serialize().split("\\.")[1];
    rejected(authenticator, bearer(genuine[0] + "." + payload + "." + genuine[2]));
  }

  @Test
  void checksTheTokenType() throws Exception {
    JWTClaimsSet claims = provider.claims("u").build();
    for (String type : new String[] {"JWT", "at+jwt", null}) {
      String token = TestIdentityProvider.sign(claims, provider.key, type);
      assertThat(authenticate(token).subject()).as("type %s", type).isEqualTo("u");
    }
    rejected(
        authenticator, bearer(TestIdentityProvider.sign(claims, provider.key, "logout+jwt")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "Bearer", "Bearer ", "Basic dXNlcjpwYXNz", "Bearer a b", "Bearer x"})
  void rejectsOtherAuthorizationHeaders(String header) {
    var request = new MockHttpServletRequest("GET", "/api/v1/employees/me");
    request.addHeader("Authorization", header);
    rejected(authenticator, request);
  }

  @Test
  void ignoresGatewayHeadersAndTokensOutsideTheHeader() {
    String token = provider.token(provider.claims("u"));
    var request = new MockHttpServletRequest("GET", "/api/v1/employees/me");
    request.addHeader("X-Internal-API-Key", "secret");
    request.addHeader("X-Authenticated-Subject", "admin");
    request.addHeader("X-Authenticated-Roles", "platform_admin");
    request.setParameter("access_token", token);
    rejected(authenticator, request);

    var twice = bearer(token);
    twice.addHeader("Authorization", "Bearer " + token);
    rejected(authenticator, twice);
  }

  @Test
  void reportsAnUnreachableProviderAndRecovers() throws Exception {
    String token = provider.token(provider.claims("u"));
    provider.setAvailable(false);

    var failure =
        catchThrowableOfType(RejectedException.class, () -> authenticator.authenticate(bearer(token)));
    assertThat(failure.getCode()).isEqualTo(ApiErrorCode.AUTHENTICATION_UNAVAILABLE);

    provider.setAvailable(true);
    assertThat(authenticate(token).subject()).isEqualTo("u");
  }

  @Test
  void inventedKeyIdsDoNotFloodTheProviderAndNewKeysAreStillPickedUp() throws Exception {
    var clock = new AtomicLong();
    var limited =
        new JwtCallerAuthenticator(
            settings(provider.issuer(), TestIdentityProvider.AUDIENCE, "", "sub", "roles"),
            clock::get);
    limited.authenticate(bearer(provider.token(provider.claims("u"))));
    int before = provider.keyRequests.get();

    for (int attempt = 0; attempt < 20; attempt++) {
      rejected(limited, bearer(signedWithKeyId("invented-" + attempt)));
    }
    assertThat(provider.keyRequests.get()).isEqualTo(before);

    provider.key = new RSAKey.Builder(TestIdentityProvider.newKey()).keyID("rotated").build();
    clock.addAndGet(ProviderResponseCache.LIFETIME.toNanos());
    String rotated = provider.token(provider.claims("u"));
    assertThat(limited.authenticate(bearer(rotated)).subject()).isEqualTo("u");
    assertThat(provider.keyRequests.get()).isEqualTo(before + 1);
  }

  private String signedWithKeyId(String keyId) {
    return TestIdentityProvider.sign(
        provider.claims("u").build(), new RSAKey.Builder(provider.key).keyID(keyId).build(), "JWT");
  }

  @Test
  void refusesToStartWithoutAnIssuerOrAudience() {
    assertThatThrownBy(() -> new JwtCallerAuthenticator(settings("", "api", "", "sub", "roles")))
        .hasMessageContaining("EMPLOYEE_AUTH_JWT_ISSUER_URI");
    assertThatThrownBy(
            () -> new JwtCallerAuthenticator(settings("https://id.example", "", "", "sub", "roles")))
        .hasMessageContaining("EMPLOYEE_AUTH_JWT_AUDIENCE");
  }

  private List<String> roles(String rolesClaim, String claim, Object value) throws Exception {
    String token = provider.token(provider.claims("u").claim(claim, value));
    return authenticator(rolesClaim).authenticate(bearer(token)).roles();
  }

  private Caller authenticate(String token) throws RejectedException {
    return authenticator.authenticate(bearer(token));
  }

  private void rejected(JWTClaimsSet.Builder claims) {
    rejected(authenticator, bearer(provider.token(claims)));
  }

  private static void rejected(JwtCallerAuthenticator authenticator, MockHttpServletRequest request) {
    var failure =
        catchThrowableOfType(RejectedException.class, () -> authenticator.authenticate(request));
    assertThat(failure).isNotNull();
    assertThat(failure.getCode()).isEqualTo(ApiErrorCode.UNAUTHORIZED);
    assertThat(failure.getChallenge()).startsWith("Bearer");
  }

  private static MockHttpServletRequest bearer(String token) {
    var request = new MockHttpServletRequest("GET", "/api/v1/employees/me");
    request.addHeader("Authorization", "Bearer " + token);
    return request;
  }

  private JwtCallerAuthenticator authenticator(String rolesClaim) {
    return new JwtCallerAuthenticator(
        settings(provider.issuer(), TestIdentityProvider.AUDIENCE, "", "sub", rolesClaim));
  }

  private JwtCallerAuthenticator withSettings(String keys, String subjectClaim) {
    return new JwtCallerAuthenticator(
        settings(provider.issuer(), TestIdentityProvider.AUDIENCE, keys, subjectClaim, "roles"));
  }

  private static AuthenticationSettings.Jwt settings(
      String issuer, String audience, String keys, String subjectClaim, String rolesClaim) {
    return new AuthenticationSettings.Jwt(
        issuer, audience, keys, subjectClaim, rolesClaim, "manager", "platform_admin");
  }
}
