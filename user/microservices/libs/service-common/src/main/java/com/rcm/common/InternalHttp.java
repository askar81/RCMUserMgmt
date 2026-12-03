package com.rcm.common;

import java.time.Duration;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Builds clients for calling other services in the platform: internal token attached, short timeouts. */
public final class InternalHttp {

	private InternalHttp() {
	}

	public static RestClient client(String baseUrl, String internalToken) {
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(2));
		factory.setReadTimeout(Duration.ofSeconds(5));
		return RestClient.builder()
				.baseUrl(baseUrl)
				.requestFactory(factory)
				.defaultHeader(InternalTokenFilter.HEADER, internalToken)
				.build();
	}
}
