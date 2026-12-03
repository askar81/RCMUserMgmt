package com.rcm.gateway;

import java.time.Duration;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.GatewayFilterSpec;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.cloud.gateway.support.RouteMetadataUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

/**
 * The single entry point of RCM User Management, on port 8082. It keeps the URLs the React app and
 * RCM Charge already use, and routes each to the service that owns it. Services are not published
 * outside the Docker network. It also fronts the RCM Rules service ({@code /api/evaluate/**},
 * {@code /api/rules/**}), which runs as its own application.
 */
@SpringBootApplication
@EnableConfigurationProperties(ApiGatewayApplication.GatewayProperties.class)
public class ApiGatewayApplication {

	public static void main(String[] args) {
		SpringApplication.run(ApiGatewayApplication.class, args);
	}

	/**
	 * @param internal.token   attached to every forwarded request; services reject requests without it
	 * @param access.apiKey    key RCM apps send as {@code X-API-Key} to {@code /api/access/**}
	 * @param services         base URLs of the backend services
	 */
	@ConfigurationProperties("rcm")
	public record GatewayProperties(Internal internal, Access access, Services services) {

		public record Internal(String token) {
		}

		public record Access(String apiKey) {
		}

		/** {@code rulesUrl}: the RCM Rules service (database-backed Drools, its own application). */
		public record Services(String identityUrl, String accessUrl, String auditUrl, String rulesUrl) {
		}
	}

	/** Headers of this platform that must not reach the RCM Rules service, which is a separate application. */
	private static final String[] NOT_FOR_RULES = { GatewayFilters.INTERNAL_TOKEN, GatewayFilters.ACTOR_ID,
			GatewayFilters.ACTOR_NAME, GatewayFilters.ACTOR_PERMISSIONS, GatewayFilters.ACTOR_ALL_CLIENTS,
			GatewayFilters.ACTOR_CLIENTS };

	@Bean
	RouteLocator routes(RouteLocatorBuilder builder, GatewayProperties props) {
		String rulesUrl = props.services().rulesUrl();
		return builder.routes()
				// RCM Rules: rule evaluation for RCM Charge, retried briefly when the service is starting or
				// restarting (it changes nothing, and carries no body).
				.route("rules-evaluate-person", r -> r.path("/api/evaluate/person/**")
						.filters(f -> removeHeaders(f, NOT_FOR_RULES)
								.retry((retry) -> retry.setRetries(2)
										.setMethods(HttpMethod.POST, HttpMethod.GET)
										.setStatuses(HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.BAD_GATEWAY)
										.setBackoff(Duration.ofMillis(300), Duration.ofSeconds(2), 2)))
						.metadata(RouteMetadataUtils.CONNECT_TIMEOUT_ATTR, 2000)
						.metadata(RouteMetadataUtils.RESPONSE_TIMEOUT_ATTR, 10000)
						.uri(rulesUrl))
				// RCM Rules: evaluation of posted data, and the rules API (the service signs callers in itself).
				.route("rules", r -> r.path("/api/evaluate", "/api/evaluate/**", "/api/rules", "/api/rules/**")
						.filters(f -> removeHeaders(f, NOT_FOR_RULES))
						.metadata(RouteMetadataUtils.CONNECT_TIMEOUT_ATTR, 2000)
						.metadata(RouteMetadataUtils.RESPONSE_TIMEOUT_ATTR, 30000)
						.uri(rulesUrl))
				// Users, passwords, sign-in for other RCM apps, client list, demo reset.
				.route("identity", r -> r.path("/api/access/**", "/api/users", "/api/users/**", "/api/departments",
						"/api/clients", "/api/reset")
						.uri(props.services().identityUrl()))
				// Roles, permission catalog, permission matrix.
				.route("access", r -> r.path("/api/roles", "/api/roles/**", "/api/permissions")
						.uri(props.services().accessUrl()))
				// Activity log.
				.route("audit", r -> r.path("/api/activity")
						.uri(props.services().auditUrl()))
				.build();
	}

	private static GatewayFilterSpec removeHeaders(GatewayFilterSpec filters, String... names) {
		for (String name : names) {
			filters.removeRequestHeader(name);
		}
		return filters;
	}
}
