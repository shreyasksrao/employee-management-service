package com.shreyasks.employeemanagement.http;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Reuses the identity provider's last successful answer for a short time. The token library fetches
 * the signing keys again for every unknown key ID, and anyone can send a token with an invented one;
 * without this, such tokens would be turned into the same number of requests to the provider.
 */
final class ProviderResponseCache implements ClientHttpRequestInterceptor {
  /** Also the longest a newly published signing key can go unnoticed. */
  static final Duration LIFETIME = Duration.ofSeconds(30);

  private final Map<URI, Answer> answers = new ConcurrentHashMap<>();
  private final LongSupplier nanoTime;

  ProviderResponseCache(LongSupplier nanoTime) {
    this.nanoTime = nanoTime;
  }

  @Override
  public ClientHttpResponse intercept(
      HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
    Answer known = answers.get(request.getURI());
    if (known != null && nanoTime.getAsLong() - known.receivedAt() < LIFETIME.toNanos()) {
      return known.response();
    }
    ClientHttpResponse response = execution.execute(request, body);
    if (!response.getStatusCode().is2xxSuccessful()) return response;
    try (response) {
      Answer answer =
          new Answer(
              response.getStatusCode(),
              HttpHeaders.copyOf(response.getHeaders()),
              response.getBody().readAllBytes(),
              nanoTime.getAsLong());
      answers.put(request.getURI(), answer);
      return answer.response();
    }
  }

  private record Answer(HttpStatusCode status, HttpHeaders headers, byte[] body, long receivedAt) {
    ClientHttpResponse response() {
      return new ClientHttpResponse() {
        @Override
        public HttpStatusCode getStatusCode() {
          return status;
        }

        @Override
        public String getStatusText() {
          return "";
        }

        @Override
        public HttpHeaders getHeaders() {
          return headers;
        }

        @Override
        public InputStream getBody() {
          return new ByteArrayInputStream(body);
        }

        @Override
        public void close() {}
      };
    }
  }
}
