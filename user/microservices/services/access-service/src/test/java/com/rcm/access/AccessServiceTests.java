package com.rcm.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.rcm.common.Actor;
import com.rcm.common.InternalTokenFilter;

@SpringBootTest(properties = {
		"rcm.internal.token=test-token",
		"rcm.audit.url=http://localhost:1",
		"rcm.audit.relay-interval=3600000" })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccessServiceTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	RoleService roles;

	@Autowired
	JdbcClient jdbc;

	@BeforeEach
	void reset() {
		roles.reset();
		jdbc.sql("delete from outbox_event").update();
	}

	private static MockHttpServletRequestBuilder internal(MockHttpServletRequestBuilder request) {
		return request.header(InternalTokenFilter.HEADER, "test-token");
	}

	private static MockHttpServletRequestBuilder asActor(MockHttpServletRequestBuilder request, String permissions) {
		return internal(request).header(Actor.ID, "u-1001").header(Actor.NAME, "Priya+Raman")
				.header(Actor.PERMISSIONS, permissions).header(Actor.ALL_CLIENTS, "true");
	}

	@Test
	void requestsWithoutTheInternalTokenAreRejected() throws Exception {
		mvc.perform(get("/api/roles")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/roles").header(InternalTokenFilter.HEADER, "wrong")).andExpect(status().isUnauthorized());
		mvc.perform(get("/actuator/health")).andExpect(status().isOk());
	}

	@Test
	void listsSeededRolesWithAdminHoldingEveryPermission() throws Exception {
		mvc.perform(internal(get("/api/roles")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(6)))
				.andExpect(jsonPath("$[0].id").value("admin"))
				.andExpect(jsonPath("$[0].locked").value(true))
				.andExpect(jsonPath("$[0].permissions", hasSize(PermissionCatalog.ALL_IDS.size())))
				.andExpect(jsonPath("$[2].restrictions[0]").value("Changing patient demographics"));
		mvc.perform(internal(get("/api/permissions"))).andExpect(jsonPath("$", hasSize(30)));
	}

	@Test
	void updatingPermissionsRequiresAnActorWithRolesManage() throws Exception {
		String body = "{\"biller\":[\"patient.view\"]}";
		mvc.perform(internal(put("/api/roles/permissions")).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mvc.perform(asActor(put("/api/roles/permissions"), "users.view").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("Your role does not include the Assign Roles & Permissions permission."));
	}

	@Test
	void updatesPermissionsInCatalogOrderSkipsLockedRolesAndAudits() throws Exception {
		mvc.perform(asActor(put("/api/roles/permissions"), "roles.manage").contentType(MediaType.APPLICATION_JSON)
				.content("{\"biller\":[\"reports.export\",\"patient.view\"],\"admin\":[]}"))
				.andExpect(status().isOk());

		Role biller = roles.list().stream().filter(r -> r.id().equals("biller")).findFirst().orElseThrow();
		assertThat(biller.permissions()).containsExactly("patient.view", "reports.export");
		Role admin = roles.list().getFirst();
		assertThat(admin.permissions()).hasSize(PermissionCatalog.ALL_IDS.size());

		var events = jdbc.sql("select actor, type, message from outbox_event").query((rs, i) ->
				rs.getString("actor") + "|" + rs.getString("type") + "|" + rs.getString("message")).list();
		assertThat(events).containsExactly("Priya Raman|permissions_updated|Updated permissions for Billing / Claims (+1 granted, −6 revoked)");
	}

	@Test
	void rejectsUnknownPermissionsAndRolesWithoutChangingAnything() throws Exception {
		mvc.perform(asActor(put("/api/roles/permissions"), "roles.manage").contentType(MediaType.APPLICATION_JSON)
				.content("{\"biller\":[\"made.up\"]}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Unknown permissions: made.up"));
		mvc.perform(asActor(put("/api/roles/permissions"), "roles.manage").contentType(MediaType.APPLICATION_JSON)
				.content("{\"nope\":[]}"))
				.andExpect(status().isBadRequest());
		assertThat(jdbc.sql("select count(*) from outbox_event").query(Long.class).single()).isZero();
	}
}
