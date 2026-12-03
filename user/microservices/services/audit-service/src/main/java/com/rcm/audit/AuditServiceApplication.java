package com.rcm.audit;

import java.nio.file.Files;
import java.nio.file.Path;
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

import com.rcm.common.AuditEvent;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootApplication
public class AuditServiceApplication {

	private static final Logger log = LoggerFactory.getLogger(AuditServiceApplication.class);

	public static void main(String[] args) {
		SpringApplication.run(AuditServiceApplication.class, args);
	}

	/** First start: import the monolith's activity log when configured, otherwise the demo history. */
	@Bean
	ApplicationRunner initializeActivity(ActivityRepository activity, JsonMapper json, @Value("${rcm.legacy-file:}") String legacyFile) {
		return args -> {
			if (!activity.isEmpty()) {
				return;
			}
			List<AuditEvent> legacy = readLegacyActivity(json, legacyFile);
			activity.insertNew(legacy.isEmpty() ? ActivityController.seed(Instant.now()) : legacy);
			log.info(legacy.isEmpty() ? "Seeded demo activity" : "Imported {} activity entries from {}", legacy.size(), legacyFile);
		};
	}

	static List<AuditEvent> readLegacyActivity(JsonMapper json, String legacyFile) {
		if (legacyFile == null || legacyFile.isBlank() || !Files.exists(Path.of(legacyFile))) {
			return List.of();
		}
		JsonNode root = json.readTree(Path.of(legacyFile).toFile());
		List<AuditEvent> events = new ArrayList<>();
		for (JsonNode a : root.path("activity")) {
			events.add(new AuditEvent(a.path("id").asString(), a.path("type").asString(),
					Instant.parse(a.path("timestamp").asString()), a.path("actor").asString(), a.path("message").asString()));
		}
		return events;
	}
}
