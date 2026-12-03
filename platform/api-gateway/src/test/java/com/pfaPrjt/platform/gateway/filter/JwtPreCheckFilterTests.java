package com.pfaPrjt.platform.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.server.ResponseStatusException;

import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class JwtPreCheckFilterTests {

    private static final List<String> PUBLIC = List.of("/api/v1/auth/login", "/api/v1/auth/refresh");

    private final AtomicBoolean forwarded = new AtomicBoolean();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.set(true);
        return Mono.empty();
    };

    @Test
    void validTokenIsForwarded() {
        JwtPreCheckFilter filter = new JwtPreCheckFilter(token -> Mono.just(jwt()), PUBLIC);
        StepVerifier.create(filter.filter(exchange("/api/v1/users/me", "Bearer good"), chain)).verifyComplete();
        assertThat(forwarded).isTrue();
    }

    @Test
    void missingTokenIsRejected() {
        JwtPreCheckFilter filter = new JwtPreCheckFilter(token -> Mono.just(jwt()), PUBLIC);
        expectStatus(filter.filter(exchange("/api/v1/users/me", null), chain), HttpStatus.UNAUTHORIZED);
        expectStatus(filter.filter(exchange("/api/v1/users/me", "Basic abc"), chain), HttpStatus.UNAUTHORIZED);
        expectStatus(filter.filter(exchange("/api/v1/users/me", "Bearer "), chain), HttpStatus.UNAUTHORIZED);
        assertThat(forwarded).isFalse();
    }

    @Test
    void invalidOrExpiredTokenIsRejected() {
        ReactiveJwtDecoder rejecting = token -> Mono.error(new BadJwtException("expired"));
        JwtPreCheckFilter filter = new JwtPreCheckFilter(rejecting, PUBLIC);
        expectStatus(filter.filter(exchange("/api/v1/users/me", "Bearer bad"), chain), HttpStatus.UNAUTHORIZED);
        assertThat(forwarded).isFalse();
    }

    @Test
    void unavailableKeysAreAServerSideProblem() {
        ReactiveJwtDecoder failing = token -> Mono.error(new JwtException("Couldn't retrieve remote JWK set"));
        JwtPreCheckFilter filter = new JwtPreCheckFilter(failing, PUBLIC);
        expectStatus(filter.filter(exchange("/api/v1/users/me", "Bearer any"), chain), HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void publicPathsAndPreflightNeedNoToken() {
        ReactiveJwtDecoder neverCalled = token -> Mono.error(new AssertionError("decoder called"));
        JwtPreCheckFilter filter = new JwtPreCheckFilter(neverCalled, PUBLIC);

        StepVerifier.create(filter.filter(exchange("/api/v1/auth/login/", null), chain)).verifyComplete();
        assertThat(forwarded).isTrue();

        forwarded.set(false);
        MockServerWebExchange preflight = MockServerWebExchange.from(MockServerHttpRequest
                .options("/api/v1/users/me").header("Origin", "http://localhost:4200"));
        StepVerifier.create(filter.filter(preflight, chain)).verifyComplete();
        assertThat(forwarded).isTrue();
    }

    private static void expectStatus(Mono<Void> result, HttpStatus status) {
        StepVerifier.create(result)
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOfSatisfying(ResponseStatusException.class,
                                e -> assertThat(e.getStatusCode()).isEqualTo(status)))
                .verify();
    }

    private static MockServerWebExchange exchange(String path, String authorization) {
        MockServerHttpRequest.BaseBuilder<?> request = MockServerHttpRequest.get(path);
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return MockServerWebExchange.from(request);
    }

    private static Jwt jwt() {
        return Jwt.withTokenValue("good").header("alg", "RS256").subject("user")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
    }
}
