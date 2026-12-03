package com.rcm.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the real gateway against a stub that plays identity-, access- and audit-service and echoes back
 * the method, path and headers it received.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"rcm.internal.token=gw-token",
		"rcm.access.api-key=key-1" })
class ApiGatewayTests {

	static final HttpServer STUB = startStub();

	@DynamicPropertySource
	static void services(DynamicPropertyRegistry registry) {
		String url = "http://localhost:" + STUB.getAddress().getPort();
		registry.add("rcm.services.identity-url", () -> url);
		registry.add("rcm.services.access-url", () -> url);
		registry.add("rcm.services.audit-url", () -> url);
		registry.add("rcm.services.rules-url", () -> url);
	}

	/** Calls to the stub's "starting up" path: the first answers 503, the next ones 200. */
	static final AtomicInteger STARTING_CALLS = new AtomicInteger();

	@AfterAll
	static void stop() {
		STUB.stop(0);
	}

	@Value("${local.server.port}")
	int port;

	final HttpClient http = HttpClient.newHttpClient();
	final JsonMapper json = JsonMapper.builder().build();

	// ---------------------------------------------------------------- stub

	private static HttpServer startStub() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
			server.createContext("/", ApiGatewayTests::handle);
			server.start();
			return server;
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void handle(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();
		String body;
		int status = 200;
		if (path.equals("/api/evaluate/person/503") && STARTING_CALLS.incrementAndGet() == 1) {
			status = 503;
			body = "{\"detail\":\"The rules have not been loaded yet.\"}";
		}
		else if (path.startsWith("/internal/actors/")) {
			String id = path.substring("/internal/actors/".length());
			body = switch (id) {
				case "u-active" -> """
						{"id":"u-active","name":"José Núñez","active":true,"roleId":"admin",
						 "permissions":["users.edit","roles.manage"],"allClients":false,"clients":["DEMO","DEMO2"]}""";
				case "u-inactive" -> """
						{"id":"u-inactive","name":"Old User","active":false,"roleId":"coder","permissions":[],"allClients":false,"clients":[]}""";
				default -> null;
			};
			if (body == null) {
				status = 404;
				body = "{\"message\":\"Unknown user.\",\"fieldErrors\":{}}";
			}
		} else {
			Map<String, String> headers = new TreeMap<>();
			ex.getRequestHeaders().forEach((k, v) -> headers.put(k.toLowerCase(), String.join(",", v)));
			StringBuilder sb = new StringBuilder("{\"method\":\"" + ex.getRequestMethod() + "\",\"path\":\"" + path + "\",\"headers\":{");
			headers.forEach((k, v) -> sb.append('"').append(k).append("\":\"").append(v.replace("\"", "\\\"")).append("\","));
			if (!headers.isEmpty()) sb.setLength(sb.length() - 1);
			body = sb.append("}}").toString();
		}
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().set("Content-Type", "application/json");
		ex.sendResponseHeaders(status, bytes.length);
		ex.getResponseBody().write(bytes);
		ex.close();
	}

	// ---------------------------------------------------------------- helpers

	private HttpResponse<String> send(String method, String path, String... headers) throws Exception {
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
				.method(method, method.equals("GET") ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString("{}"));
		if (!method.equals("GET")) b.header("Content-Type", "application/json");
		for (int i = 0; i < headers.length; i += 2) b.header(headers[i], headers[i + 1]);
		return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
	}

	private JsonNode forwardedHeaders(HttpResponse<String> response) {
		assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
		return json.readTree(response.body()).path("headers");
	}

	// ---------------------------------------------------------------- tests

	@Test
	void accessApiRequiresTheApiKeyAndDoesNotForwardIt() throws Exception {
		HttpResponse<String> missing = send("GET", "/api/access/users/admin");
		assertThat(missing.statusCode()).isEqualTo(401);
		assertThat(missing.body()).contains("Missing or invalid API key.");
		assertThat(send("GET", "/api/access/users/admin", "X-API-Key", "wrong").statusCode()).isEqualTo(401);

		JsonNode headers = forwardedHeaders(send("POST", "/api/access/authenticate", "X-API-Key", "key-1"));
		assertThat(headers.path("x-internal-token").asString()).isEqualTo("gw-token");
		assertThat(headers.has("x-api-key")).isFalse();
	}

	@Test
	void callerCannotSpoofTrustedHeaders() throws Exception {
		JsonNode headers = forwardedHeaders(send("GET", "/api/users",
				"X-Actor-Id", "u-evil", "X-Actor-Permissions", "roles.manage", "X-Internal-Token", "guess"));
		assertThat(headers.has("x-actor-id")).isFalse();
		assertThat(headers.has("x-actor-permissions")).isFalse();
		assertThat(headers.path("x-internal-token").asString()).isEqualTo("gw-token");
	}

	@Test
	void userIdIsResolvedIntoActorHeaders() throws Exception {
		JsonNode headers = forwardedHeaders(send("POST", "/api/users", "X-User-Id", "u-active"));
		assertThat(headers.path("x-actor-id").asString()).isEqualTo("u-active");
		assertThat(headers.path("x-actor-name").asString()).isEqualTo("Jos%C3%A9+N%C3%BA%C3%B1ez");
		assertThat(headers.path("x-actor-permissions").asString()).isEqualTo("users.edit,roles.manage");
		assertThat(headers.path("x-actor-all-clients").asString()).isEqualTo("false");
		assertThat(headers.path("x-actor-clients").asString()).isEqualTo("DEMO,DEMO2");
		assertThat(headers.has("x-user-id")).isFalse();
	}

	@Test
	void changesNeedAKnownActiveUserButReadsDoNot() throws Exception {
		HttpResponse<String> unknown = send("PUT", "/api/roles/permissions", "X-User-Id", "u-nobody");
		assertThat(unknown.statusCode()).isEqualTo(401);
		assertThat(unknown.body()).contains("Unknown user.");
		HttpResponse<String> inactive = send("POST", "/api/reset", "X-User-Id", "u-inactive");
		assertThat(inactive.statusCode()).isEqualTo(403);
		assertThat(inactive.body()).contains("Your account is inactive.");

		JsonNode read = forwardedHeaders(send("GET", "/api/activity", "X-User-Id", "u-nobody"));
		assertThat(read.has("x-actor-id")).isFalse();
	}

	@Test
	void rulesCallsAreRoutedToTheRulesServiceWithoutPlatformHeaders() throws Exception {
		HttpResponse<String> evaluate = send("POST", "/api/evaluate/person/1000002?asOf=2026-10-01&client=DEMO",
				"Authorization", "Basic YWRtaW46eA==", "X-User-Id", "u-active");
		JsonNode echo = json.readTree(evaluate.body());
		assertThat(evaluate.statusCode()).as(evaluate.body()).isEqualTo(200);
		assertThat(echo.path("path").asString()).isEqualTo("/api/evaluate/person/1000002");
		JsonNode headers = echo.path("headers");
		assertThat(headers.path("authorization").asString()).isEqualTo("Basic YWRtaW46eA==");
		assertThat(headers.has("x-internal-token")).isFalse();
		assertThat(headers.has("x-actor-id")).isFalse();
		assertThat(headers.has("x-actor-permissions")).isFalse();

		for (String path : new String[] { "/api/evaluate", "/api/rules", "/api/rules/status" }) {
			HttpResponse<String> r = send(path.equals("/api/rules/status") ? "GET" : "POST", path);
			assertThat(json.readTree(r.body()).path("path").asString()).as(path).isEqualTo(path);
			assertThat(json.readTree(r.body()).path("headers").has("x-internal-token")).as(path).isFalse();
		}
		// The rules service's screen-only APIs are not published through the gateway.
		assertThat(send("GET", "/api/catalog").statusCode()).isEqualTo(404);
	}

	@Test
	void evaluationIsRetriedWhileTheRulesServiceIsStarting() throws Exception {
		HttpResponse<String> r = send("POST", "/api/evaluate/person/503");
		assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
		assertThat(STARTING_CALLS.get()).isEqualTo(2);
	}

	@Test
	void routesOnlyThePublicApi() throws Exception {
		for (String path : new String[] { "/api/users", "/api/departments", "/api/clients", "/api/roles", "/api/permissions", "/api/activity" }) {
			assertThat(json.readTree(send("GET", path).body()).path("path").asString()).as(path).isEqualTo(path);
		}
		assertThat(send("GET", "/internal/actors/u-active").statusCode()).isEqualTo(404);
		assertThat(send("GET", "/api/unknown").statusCode()).isEqualTo(404);
	}
}
