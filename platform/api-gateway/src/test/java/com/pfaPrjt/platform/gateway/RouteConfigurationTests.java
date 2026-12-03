package com.pfaPrjt.platform.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import reactor.core.publisher.Mono;

/** Checks the routes loaded from infrastructure/config-repo/api-gateway.yml. */
@SpringBootTest
class RouteConfigurationTests {

    @Autowired
    private RouteLocator routeLocator;

    @Test
    void identityRouteTargetsIdentityServiceThroughLoadBalancer() {
        Route route = routeLocator.getRoutes()
                .filter(r -> r.getId().equals("identity-service"))
                .blockFirst();

        assertThat(route).isNotNull();
        assertThat(route.getUri()).isEqualTo(URI.create("lb://identity-service"));
        assertThat(matches(route, "/api/v1/auth/login")).isTrue();
        assertThat(matches(route, "/api/v1/access/roles")).isTrue();
        assertThat(matches(route, "/api/v1/users")).isFalse();
        // The JWKS endpoint is internal: no route exposes it.
        assertThat(matches(route, "/.well-known/jwks.json")).isFalse();
    }

    @Test
    void userRouteTargetsUserService() {
        Route route = routeLocator.getRoutes()
                .filter(r -> r.getId().equals("user-service"))
                .blockFirst();

        assertThat(route).isNotNull();
        assertThat(route.getUri()).isEqualTo(URI.create("lb://user-service"));
        assertThat(matches(route, "/api/v1/users/me")).isTrue();
    }

    @Test
    void sampleServiceRouteIsGone() {
        assertThat(routeLocator.getRoutes().map(Route::getId).collectList().block())
                .doesNotContain("sample-service");
    }

    @Test
    void allBusinessRoutesFromReadmeAreDefined() {
        assertThat(routeLocator.getRoutes().map(Route::getId).collectList().block())
                .contains("identity-service", "user-service", "document-service", "request-service",
                        "assistant-service", "notification-service", "audit-service", "reporting-service");
    }

    private static boolean matches(Route route, String path) {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get(path));
        return Boolean.TRUE.equals(Mono.from(route.getPredicate().apply(exchange)).block());
    }
}
