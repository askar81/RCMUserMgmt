package com.rcm.access;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootApplication
public class AccessServiceApplication {

	private static final Logger log = LoggerFactory.getLogger(AccessServiceApplication.class);

	public static void main(String[] args) {
		SpringApplication.run(AccessServiceApplication.class, args);
	}

	/** Seeds roles on first start, importing them from the monolith's data file when one is configured. */
	@Bean
	ApplicationRunner initializeRoles(RoleService service, JsonMapper json, @Value("${rcm.legacy-file:}") String legacyFile) {
		return args -> {
			List<Role> legacy = readLegacyRoles(json, legacyFile);
			if (service.initializeIfEmpty(legacy)) {
				log.info(legacy.isEmpty() ? "Seeded default roles" : "Imported {} roles from {}", legacy.size(), legacyFile);
			}
			service.syncLockedRoles();
		};
	}

	static List<Role> readLegacyRoles(JsonMapper json, String legacyFile) {
		if (legacyFile == null || legacyFile.isBlank() || !Files.exists(Path.of(legacyFile))) {
			return List.of();
		}
		JsonNode root = json.readTree(Path.of(legacyFile).toFile());
		List<Role> roles = new ArrayList<>();
		for (JsonNode r : root.path("roles")) {
			roles.add(new Role(r.path("id").asString(), r.path("name").asString(), r.path("description").asString(),
					r.path("color").asString(), PermissionCatalog.ordered(strings(r.path("permissions"))),
					strings(r.path("restrictions")), r.path("locked").asBoolean()));
		}
		return roles;
	}

	private static List<String> strings(JsonNode array) {
		List<String> values = new ArrayList<>();
		array.forEach(v -> values.add(v.asString()));
		return values;
	}
}
