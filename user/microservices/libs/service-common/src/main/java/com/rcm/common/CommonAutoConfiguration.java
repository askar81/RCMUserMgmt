package com.rcm.common;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Wires the shared plumbing into every service that depends on service-common. */
@AutoConfiguration
@EnableConfigurationProperties(CommonAutoConfiguration.PlatformProperties.class)
@Import(ApiExceptionHandler.class)
public class CommonAutoConfiguration {

	/**
	 * @param internal.token shared secret the gateway and services attach to every internal call
	 * @param audit.url      base URL of audit-service; services that set it get an {@link AuditOutbox}
	 */
	@ConfigurationProperties("rcm")
	public record PlatformProperties(Internal internal, Audit audit) {

		public record Internal(String token) {
		}

		public record Audit(String url) {
		}

		public String internalToken() {
			return internal == null ? null : internal.token();
		}
	}

	@Bean
	FilterRegistrationBean<InternalTokenFilter> internalTokenFilter(PlatformProperties props) {
		FilterRegistrationBean<InternalTokenFilter> registration = new FilterRegistrationBean<>(
				new InternalTokenFilter(props.internalToken()));
		registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
		return registration;
	}

	@Configuration(proxyBeanMethods = false)
	@ConditionalOnProperty("rcm.audit.url")
	@EnableScheduling
	static class OutboxConfiguration {

		@Bean
		AuditOutbox auditOutbox(JdbcClient jdbc, PlatformProperties props) {
			return new AuditOutbox(jdbc, InternalHttp.client(props.audit().url(), props.internalToken()));
		}
	}
}
