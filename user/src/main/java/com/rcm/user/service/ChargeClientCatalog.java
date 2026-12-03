package com.rcm.user.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.rcm.user.config.ChargeProperties;
import com.rcm.user.model.ClientDirectory;

/**
 * Reads clients from RCM Charge ({@code GET /api/access/clients}). Successful results are cached
 * for a minute; failures for a few seconds so an outage doesn't stall every request.
 */
@Component
class ChargeClientCatalog implements ClientCatalog {

	private static final Logger log = LoggerFactory.getLogger(ChargeClientCatalog.class);

	private static final Duration SUCCESS_TTL = Duration.ofSeconds(60);
	private static final Duration FAILURE_TTL = Duration.ofSeconds(10);

	private final RestClient http;

	private ClientDirectory cached;
	private Instant expiresAt = Instant.MIN;

	ChargeClientCatalog(ChargeProperties props) {
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(2));
		factory.setReadTimeout(Duration.ofSeconds(3));
		this.http = RestClient.builder()
				.baseUrl(props.apiUrl())
				.requestFactory(factory)
				.defaultHeader("X-API-Key", props.apiKey())
				.build();
	}

	@Override
	public synchronized ClientDirectory directory() {
		if (Instant.now().isBefore(expiresAt)) {
			return cached;
		}
		try {
			List<ClientDirectory.Client> clients = http.get()
					.uri("/api/access/clients")
					.retrieve()
					.body(new ParameterizedTypeReference<List<ClientDirectory.Client>>() {
					});
			List<ClientDirectory.Client> sorted = (clients == null ? List.<ClientDirectory.Client>of() : clients).stream()
					.sorted(Comparator.comparing(ClientDirectory.Client::clientCode))
					.toList();
			cached = new ClientDirectory(true, sorted, null);
			expiresAt = Instant.now().plus(SUCCESS_TTL);
		} catch (RestClientException e) {
			log.warn("RCM Charge client list unavailable: {}", e.getMessage());
			cached = ClientDirectory.unavailable("The client list could not be loaded from RCM Charge.");
			expiresAt = Instant.now().plus(FAILURE_TTL);
		}
		return cached;
	}
}
