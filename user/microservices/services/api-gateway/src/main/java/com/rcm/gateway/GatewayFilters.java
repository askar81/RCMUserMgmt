package com.rcm.gateway;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ServerWebExchange;

import com.rcm.gateway.ApiGatewayApplication.GatewayProperties;

import reactor.core.publisher.Mono;

/** Cross-cutting rules applied to every request before it is routed. */
final class GatewayFilters {

	static final String INTERNAL_TOKEN = "X-Internal-Token";
	static final String API_KEY = "X-API-Key";
	static final String USER_ID = "X-User-Id";

	static final String ACTOR_ID = "X-Actor-Id";
	static final String ACTOR_NAME = "X-Actor-Name";
	static final String ACTOR_PERMISSIONS = "X-Actor-Permissions";
	static final String ACTOR_ALL_CLIENTS = "X-Actor-All-Clients";
	static final String ACTOR_CLIENTS = "X-Actor-Clients";

	/** Headers only the gateway may set. Anything a caller sends under these names is dropped. */
	static final List<String> TRUSTED_HEADERS = List.of(INTERNAL_TOKEN, ACTOR_ID, ACTOR_NAME, ACTOR_PERMISSIONS,
			ACTOR_ALL_CLIENTS, ACTOR_CLIENTS);

	private GatewayFilters() {
	}

	static boolean isAccessApi(ServerHttpRequest request) {
		return request.getPath().value().startsWith("/api/access/");
	}

	static Mono<Void> error(ServerWebExchange exchange, HttpStatus status, String message) {
		ServerHttpResponse response = exchange.getResponse();
		response.setStatusCode(status);
		response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
		String body = "{\"message\":\"" + message.replace("\\", "\\\\").replace("\"", "\\\"") + "\",\"fieldErrors\":{}}";
		DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
		return response.writeWith(Mono.just(buffer));
	}

	/** 1. Drops caller-supplied trusted headers and attaches the internal token. */
	@Component
	static class TrustedHeaders implements GlobalFilter, Ordered {

		private final String token;

		TrustedHeaders(GatewayProperties props) {
			if (props.internal() == null || props.internal().token() == null || props.internal().token().isBlank()) {
				throw new IllegalStateException("rcm.internal.token (RCM_INTERNAL_TOKEN) must be set");
			}
			this.token = props.internal().token();
		}

		@Override
		public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
			ServerHttpRequest request = exchange.getRequest().mutate()
					.headers(h -> {
						TRUSTED_HEADERS.forEach(h::remove);
						h.set(INTERNAL_TOKEN, token);
					})
					.build();
			return chain.filter(exchange.mutate().request(request).build());
		}

		@Override
		public int getOrder() {
			return -300;
		}
	}

	/** 2. Other RCM apps must present the API key on /api/access/**; it is not forwarded further. */
	@Component
	static class ApiKeyCheck implements GlobalFilter, Ordered {

		private final byte[] apiKey;

		ApiKeyCheck(GatewayProperties props) {
			if (props.access() == null || props.access().apiKey() == null || props.access().apiKey().isBlank()) {
				throw new IllegalStateException("rcm.access.api-key (RCM_ACCESS_API_KEY) must be set");
			}
			this.apiKey = props.access().apiKey().getBytes(StandardCharsets.UTF_8);
		}

		@Override
		public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
			ServerHttpRequest request = exchange.getRequest();
			if (!isAccessApi(request)) {
				return chain.filter(exchange);
			}
			String presented = request.getHeaders().getFirst(API_KEY);
			if (presented == null || !MessageDigest.isEqual(apiKey, presented.getBytes(StandardCharsets.UTF_8))) {
				return error(exchange, HttpStatus.UNAUTHORIZED, "Missing or invalid API key.");
			}
			ServerHttpRequest stripped = request.mutate().headers(h -> h.remove(API_KEY)).build();
			return chain.filter(exchange.mutate().request(stripped).build());
		}

		@Override
		public int getOrder() {
			return -200;
		}
	}

	/**
	 * 3. Resolves the admin UI's {@code X-User-Id} into actor headers via identity-service. Reads work
	 * without an actor; changes need an active one. Not real authentication: the UI's user switcher picks
	 * who to act as, so this stands in until a real sign-in protects the admin UI.
	 */
	@Component
	static class ActorResolution implements GlobalFilter, Ordered {

		private static final Logger log = LoggerFactory.getLogger(ActorResolution.class);

		record ActorView(String id, String name, boolean active, String roleId, List<String> permissions,
				boolean allClients, List<String> clients) {
		}

		private final WebClient identity;

		ActorResolution(GatewayProperties props) {
			this.identity = WebClient.builder()
					.baseUrl(props.services().identityUrl())
					.defaultHeader(INTERNAL_TOKEN, props.internal().token())
					.build();
		}

		@Override
		public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
			ServerHttpRequest request = exchange.getRequest();
			if (isAccessApi(request) || !request.getPath().value().startsWith("/api/")) {
				return chain.filter(exchange);
			}
			String userId = request.getHeaders().getFirst(USER_ID);
			boolean mutating = !(HttpMethod.GET.equals(request.getMethod()) || HttpMethod.HEAD.equals(request.getMethod())
					|| HttpMethod.OPTIONS.equals(request.getMethod()));
			ServerHttpRequest withoutUserId = request.mutate().headers(h -> h.remove(USER_ID)).build();
			ServerWebExchange forwarded = exchange.mutate().request(withoutUserId).build();
			if (userId == null || userId.isBlank()) {
				return chain.filter(forwarded);
			}
			// Resolve first, then route exactly once: errors from the routed service must not re-enter here.
			Mono<Resolution> resolution = identity.get().uri("/internal/actors/{id}", userId)
					.retrieve()
					.bodyToMono(ActorView.class)
					.timeout(Duration.ofSeconds(5))
					.map(Resolution::found)
					.onErrorResume(WebClientResponseException.NotFound.class, e -> Mono.just(Resolution.UNKNOWN))
					.onErrorResume(e -> {
						log.warn("Could not resolve actor {}: {}", userId, e.toString());
						return Mono.just(Resolution.UNAVAILABLE);
					});
			return resolution.flatMap(res -> {
				if (res.kind() != Resolution.Kind.ACTIVE) {
					if (!mutating) {
						return chain.filter(forwarded);
					}
					return switch (res.kind()) {
						case UNAVAILABLE -> error(exchange, HttpStatus.SERVICE_UNAVAILABLE, "A required service is unavailable. Please try again shortly.");
						case UNKNOWN -> error(exchange, HttpStatus.UNAUTHORIZED, "Unknown user.");
						default -> error(exchange, HttpStatus.FORBIDDEN, "Your account is inactive.");
					};
				}
				ActorView actor = res.actor();
				ServerHttpRequest withActor = withoutUserId.mutate().headers(h -> {
					h.set(ACTOR_ID, actor.id());
					h.set(ACTOR_NAME, URLEncoder.encode(actor.name(), StandardCharsets.UTF_8));
					h.set(ACTOR_PERMISSIONS, String.join(",", actor.permissions()));
					h.set(ACTOR_ALL_CLIENTS, Boolean.toString(actor.allClients()));
					h.set(ACTOR_CLIENTS, String.join(",", actor.clients()));
				}).build();
				return chain.filter(exchange.mutate().request(withActor).build());
			});
		}

		/** Outcome of looking up the actor. */
		record Resolution(Kind kind, ActorView actor) {

			enum Kind { ACTIVE, INACTIVE, UNKNOWN, UNAVAILABLE }

			static final Resolution UNKNOWN = new Resolution(Kind.UNKNOWN, null);
			static final Resolution UNAVAILABLE = new Resolution(Kind.UNAVAILABLE, null);

			static Resolution found(ActorView actor) {
				return new Resolution(actor.active() ? Kind.ACTIVE : Kind.INACTIVE, actor);
			}
		}

		@Override
		public int getOrder() {
			return -100;
		}
	}
}
