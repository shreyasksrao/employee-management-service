package com.shreyasks.employeemanagement.http;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** A minimal OpenID Connect provider on loopback: discovery, signing keys, and token signing. */
public final class TestIdentityProvider implements AutoCloseable {
  public static final String AUDIENCE = "employee-api";

  public volatile RSAKey key = newKey();
  final AtomicInteger keyRequests = new AtomicInteger();
  private final HttpServer server;
  private volatile boolean available = true;

  public TestIdentityProvider() {
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    } catch (IOException error) {
      throw new java.io.UncheckedIOException(error);
    }
    serve(
        "/.well-known/openid-configuration",
        () -> "{\"issuer\":\"" + issuer() + "\",\"jwks_uri\":\"" + issuer() + "/keys\"}");
    serve(
        "/keys",
        () -> {
          keyRequests.incrementAndGet();
          return new JWKSet(key.toPublicJWK()).toString();
        });
    server.start();
  }

  public String issuer() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  void setAvailable(boolean available) {
    this.available = available;
  }

  /** Claims of a valid access token; tests change what they need. */
  public JWTClaimsSet.Builder claims(String subject) {
    return new JWTClaimsSet.Builder()
        .issuer(issuer())
        .audience(AUDIENCE)
        .subject(subject)
        .expirationTime(Date.from(Instant.now().plusSeconds(300)));
  }

  public String token(JWTClaimsSet.Builder claims) {
    return sign(claims.build(), key, "JWT");
  }

  static String sign(JWTClaimsSet claims, RSAKey key, String type) {
    try {
      JWSHeader.Builder header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID());
      if (type != null) header.type(new JOSEObjectType(type));
      SignedJWT jwt = new SignedJWT(header.build(), claims);
      jwt.sign(new RSASSASigner(key));
      return jwt.serialize();
    } catch (com.nimbusds.jose.JOSEException error) {
      throw new IllegalStateException(error);
    }
  }

  static RSAKey newKey() {
    try {
      return new RSAKeyGenerator(2048).keyID("signing").keyUse(KeyUse.SIGNATURE).generate();
    } catch (com.nimbusds.jose.JOSEException error) {
      throw new IllegalStateException(error);
    }
  }

  @Override
  public void close() {
    server.stop(0);
  }

  private void serve(String path, Supplier<String> body) {
    server.createContext(
        path,
        exchange -> {
          try (exchange) {
            byte[] content = body.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(available ? 200 : 500, content.length);
            exchange.getResponseBody().write(content);
          }
        });
  }
}
