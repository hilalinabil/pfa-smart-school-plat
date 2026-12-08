package com.pfaPrjt.platform.gateway.filter;

import java.util.List;
import java.util.Set;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

/**
 * Rejects requests early, with a uniform 401, when the bearer token is missing, expired, or
 * badly signed. The signature is verified with the Identity &amp; Access Service public keys
 * (JWKS, cached). Public paths (sign-in flow) and CORS preflight requests pass without a token.
 *
 * <p>This is only a coarse first filter. Every service still validates the token itself and
 * performs the full permission, scope and ownership checks (README §8). The gateway must never
 * be the only place where authorization happens.
 *
 * <p>Created by {@link JwtPreCheckConfiguration} when {@code gateway.jwt-pre-check.enabled=true}.
 */
public class JwtPreCheckFilter implements GlobalFilter, Ordered {

    private static final String BEARER = "Bearer ";

    private final ReactiveJwtDecoder decoder;
    private final Set<String> publicPaths;

    public JwtPreCheckFilter(ReactiveJwtDecoder decoder, List<String> publicPaths) {
        this.decoder = decoder;
        this.publicPaths = Set.copyOf(publicPaths);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (HttpMethod.OPTIONS.equals(request.getMethod()) || isPublic(request.getPath().value())) {
            return chain.filter(exchange);
        }
        String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())
                || header.length() == BEARER.length()) {
            return Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing access token."));
        }
        return decoder.decode(header.substring(BEARER.length()).trim())
                .onErrorMap(BadJwtException.class, ex -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Invalid or expired access token.", ex))
                // Anything else (e.g. the JWKS cannot be fetched) is our problem, not the client's.
                .onErrorMap(JwtException.class, ex -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Token verification is temporarily unavailable.", ex))
                .flatMap(jwt -> chain.filter(exchange));
    }

    private boolean isPublic(String path) {
        String normalized = path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return publicPaths.contains(normalized);
    }

    /** Right after RequestIdFilter, so rejections still carry a request ID. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
