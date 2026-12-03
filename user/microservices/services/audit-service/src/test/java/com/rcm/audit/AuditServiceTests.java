package com.rcm.audit;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.rcm.common.InternalTokenFilter;

@SpringBootTest(properties = "rcm.internal.token=test-token")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuditServiceTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	ActivityController controller;

	@BeforeEach
	void reset() {
		controller.reset();
	}

	private static MockHttpServletRequestBuilder internal(MockHttpServletRequestBuilder request) {
		return request.header(InternalTokenFilter.HEADER, "test-token");
	}

	@Test
	void seededHistoryIsReturnedNewestFirst() throws Exception {
		mvc.perform(internal(get("/api/activity")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(6)))
				.andExpect(jsonPath("$[0].id").value("seed-6"))
				.andExpect(jsonPath("$[0].timestamp").isString())
				.andExpect(jsonPath("$[5].id").value("seed-1"));
	}

	@Test
	void redeliveredEventsAreStoredOnce() throws Exception {
		String event = """
				[{"id":"e-1","type":"user_created","timestamp":"2099-01-01T00:00:00Z","actor":"Priya Raman","message":"Created user X"}]""";
		for (int i = 0; i < 3; i++) {
			mvc.perform(internal(post("/internal/events")).contentType(MediaType.APPLICATION_JSON).content(event))
					.andExpect(status().isNoContent());
		}
		mvc.perform(internal(get("/api/activity")))
				.andExpect(jsonPath("$", hasSize(7)))
				.andExpect(jsonPath("$[0].id").value("e-1"))
				.andExpect(jsonPath("$[0].message").value("Created user X"));
	}

	@Test
	void eventsRequireTheInternalToken() throws Exception {
		mvc.perform(post("/internal/events").contentType(MediaType.APPLICATION_JSON).content("[]"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void limitIsClamped() throws Exception {
		mvc.perform(internal(get("/api/activity").param("limit", "2"))).andExpect(jsonPath("$", hasSize(2)));
		mvc.perform(internal(get("/api/activity").param("limit", "0"))).andExpect(jsonPath("$", hasSize(1)));
	}
}
