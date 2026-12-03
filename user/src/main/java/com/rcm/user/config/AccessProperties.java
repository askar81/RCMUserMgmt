package com.rcm.user.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param apiKey   shared secret other RCM services send in the {@code X-API-Key} header
 * @param dataFile JSON file where users, roles and activity are persisted
 */
@ConfigurationProperties("rcm.access")
public record AccessProperties(String apiKey, String dataFile) {
}
