package com.rcm.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.rcm.common.CommonAutoConfiguration.PlatformProperties;
import com.rcm.common.InternalHttp;
import com.rcm.identity.Model.ClientDirectory;
import com.rcm.identity.Model.RoleView;

/** Calls from identity-service to the other services it depends on. */
final class PlatformClients {

	private PlatformClients() {
	}

	/** Roles live in access-service. Read on every use so permission changes apply immediately. */
	@Component
	static class AccessServiceClient {

		private final RestClient http;

		AccessServiceClient(PlatformProperties props, @Value("${rcm.access-service.url}") String url) {
			this.http = InternalHttp.client(url, props.internalToken());
		}

		List<RoleView> roles() {
			List<RoleView> roles = http.get().uri("/internal/roles").retrieve()
					.body(new ParameterizedTypeReference<List<RoleView>>() {
					});
			return roles == null ? List.of() : roles;
		}

		void reset() {
			http.post().uri("/internal/reset").retrieve().toBodilessEntity();
		}
	}

	@Component
	static class AuditServiceClient {

		private final RestClient http;

		AuditServiceClient(PlatformProperties props) {
			this.http = InternalHttp.client(props.audit().url(), props.internalToken());
		}

		void reset() {
			http.post().uri("/internal/reset").retrieve().toBodilessEntity();
		}
	}

	/**
	 * Reads clients from RCM Charge ({@code GET /api/access/clients}). Successful results are cached for a
	 * minute; failures for a few seconds so an outage doesn't stall every request.
	 */
	@Component
	static class ChargeClients {

		private static final Logger log = LoggerFactory.getLogger(ChargeClients.class);
		private static final Duration SUCCESS_TTL = Duration.ofSeconds(60);
		private static final Duration FAILURE_TTL = Duration.ofSeconds(10);

		private final RestClient http;
		private ClientDirectory cached;
		private Instant expiresAt = Instant.MIN;

		ChargeClients(@Value("${rcm.charge.api-url}") String url, @Value("${rcm.charge.api-key}") String apiKey) {
			SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
			factory.setConnectTimeout(Duration.ofSeconds(2));
			factory.setReadTimeout(Duration.ofSeconds(3));
			this.http = RestClient.builder().baseUrl(url).requestFactory(factory).defaultHeader("X-API-Key", apiKey).build();
		}

		synchronized ClientDirectory directory() {
			if (Instant.now().isBefore(expiresAt)) {
				return cached;
			}
			try {
				List<ClientDirectory.Client> clients = http.get().uri("/api/access/clients").retrieve()
						.body(new ParameterizedTypeReference<List<ClientDirectory.Client>>() {
						});
				cached = new ClientDirectory(true, (clients == null ? List.<ClientDirectory.Client>of() : clients).stream()
						.sorted(Comparator.comparing(ClientDirectory.Client::clientCode)).toList(), null);
				expiresAt = Instant.now().plus(SUCCESS_TTL);
			} catch (RestClientException e) {
				log.warn("RCM Charge client list unavailable: {}", e.getMessage());
				cached = ClientDirectory.unavailable("The client list could not be loaded from RCM Charge.");
				expiresAt = Instant.now().plus(FAILURE_TTL);
			}
			return cached;
		}
	}
}
