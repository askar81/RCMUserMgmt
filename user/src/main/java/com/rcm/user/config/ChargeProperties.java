package com.rcm.user.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Connection to RCM Charge, which owns the client list.
 *
 * @param apiUrl base URL of RCM Charge
 * @param apiKey key sent as {@code X-API-Key} to {@code GET /api/access/clients}
 */
@ConfigurationProperties("rcm.charge")
public record ChargeProperties(String apiUrl, String apiKey) {
}
