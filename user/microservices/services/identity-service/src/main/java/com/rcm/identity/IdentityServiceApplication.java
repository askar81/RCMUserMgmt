package com.rcm.identity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.support.TransactionTemplate;

import com.rcm.identity.Model.AppUser;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootApplication
@EnableScheduling
public class IdentityServiceApplication {

	private static final Logger log = LoggerFactory.getLogger(IdentityServiceApplication.class);

	public static void main(String[] args) {
		SpringApplication.run(IdentityServiceApplication.class, args);
	}

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

	/**
	 * First start: import users (including password hashes and client access) from the monolith's data file
	 * when configured, otherwise seed the demo users.
	 */
	@Bean
	ApplicationRunner initializeUsers(UserRepository users, TransactionTemplate tx, JsonMapper json, Clock clock,
			@Value("${rcm.legacy-file:}") String legacyFile) {
		return args -> tx.executeWithoutResult(status -> {
			if (!users.isEmpty()) {
				return;
			}
			List<AppUser> legacy = readLegacyUsers(json, legacyFile);
			(legacy.isEmpty() ? SeedUsers.users(clock.instant()) : legacy).forEach(users::insert);
			log.info(legacy.isEmpty() ? "Seeded demo users" : "Imported {} users from {}", legacy.size(), legacyFile);
		});
	}

	static List<AppUser> readLegacyUsers(JsonMapper json, String legacyFile) {
		if (legacyFile == null || legacyFile.isBlank() || !Files.exists(Path.of(legacyFile))) {
			return List.of();
		}
		JsonNode root = json.readTree(Path.of(legacyFile).toFile());
		List<AppUser> users = new ArrayList<>();
		for (JsonNode u : root.path("users")) {
			// Users saved before client access existed have no clientCodes: they keep all clients.
			boolean legacyScope = u.path("clientCodes").isMissingNode() || u.path("clientCodes").isNull();
			List<String> codes = new ArrayList<>();
			u.path("clientCodes").forEach(c -> codes.add(c.asString()));
			users.add(new AppUser(u.path("id").asString(), u.path("username").asString(), u.path("firstName").asString(),
					u.path("lastName").asString(), u.path("email").asString(), u.path("employeeId").asString(),
					u.path("department").asString(), u.path("roleId").asString(), u.path("status").asString(),
					Instant.parse(u.path("createdAt").asString()), u.path("online").asBoolean(),
					legacyScope || u.path("allClients").asBoolean(), legacyScope ? List.of() : codes,
					textOrNull(u.path("passwordHash")), instantOrNull(u.path("passwordChangedAt"))));
		}
		return users;
	}

	private static String textOrNull(JsonNode node) {
		return node.isMissingNode() || node.isNull() ? null : node.asString();
	}

	private static Instant instantOrNull(JsonNode node) {
		String text = textOrNull(node);
		return text == null ? null : Instant.parse(text);
	}
}
