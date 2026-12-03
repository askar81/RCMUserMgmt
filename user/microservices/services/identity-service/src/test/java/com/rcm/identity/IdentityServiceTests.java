package com.rcm.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.rcm.common.Actor;
import com.rcm.common.ApiException;
import com.rcm.common.InternalTokenFilter;
import com.rcm.identity.AuthenticationFailedException.Reason;
import com.rcm.identity.Model.ClientDirectory;
import com.rcm.identity.Model.PasswordRequest;
import com.rcm.identity.Model.RoleView;
import com.rcm.identity.Model.UserAccess;
import com.rcm.identity.Model.UserRequest;
import com.rcm.identity.PlatformClients.AccessServiceClient;
import com.rcm.identity.PlatformClients.AuditServiceClient;
import com.rcm.identity.PlatformClients.ChargeClients;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
		"rcm.internal.token=test-token",
		"rcm.audit.url=http://localhost:1",
		"rcm.audit.relay-interval=3600000",
		"rcm.access-service.url=http://localhost:1" })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class IdentityServiceTests {

	/** The 30 catalog permissions, as access-service grants them to the locked Admin role. */
	static final List<String> ALL = List.of("users.view", "users.create", "users.edit", "users.delete", "roles.manage",
			"system.configure", "patient.view", "patient.edit", "eligibility.verify", "documents.upload", "encounter.view",
			"encounter.edit", "encounter.qa.release", "hl7.view", "dictionary.view", "dictionary.edit", "charts.view",
			"clinical.review", "coding.assign", "claims.generate", "claims.submit", "claims.rules", "denials.view",
			"appeals.log", "adjustments.post", "ar.followup", "reports.view", "kpi.view", "reports.export", "dashboards.global");

	static final List<RoleView> ROLES = List.of(
			new RoleView("admin", "Admin User", ALL, true),
			new RoleView("registration", "Patient Registration", List.of("patient.view", "patient.edit", "eligibility.verify",
					"documents.upload", "encounter.view", "encounter.edit"), false),
			new RoleView("coder", "Medical Coder", List.of("patient.view", "encounter.view", "encounter.qa.release", "hl7.view",
					"dictionary.view", "charts.view", "clinical.review", "coding.assign"), false),
			new RoleView("biller", "Billing / Claims", List.of("patient.view", "encounter.view", "dictionary.view", "charts.view",
					"claims.generate", "claims.submit", "claims.rules"), false),
			new RoleView("ar", "Denial / AR Specialist", List.of("patient.view", "encounter.view", "denials.view", "appeals.log",
					"adjustments.post", "ar.followup"), false),
			new RoleView("finance", "Financial Analyst", List.of("patient.view", "encounter.view", "charts.view", "reports.view",
					"kpi.view", "reports.export"), false));

	static final Actor ADMIN = new Actor("u-1001", "Priya Raman", Set.copyOf(ALL), true, List.of());

	@Autowired
	UserService service;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	MockMvc mvc;

	@MockitoBean
	AccessServiceClient access;

	@MockitoBean
	AuditServiceClient auditService;

	@MockitoBean
	ChargeClients charge;

	@BeforeEach
	void reset() {
		given(access.roles()).willReturn(ROLES);
		given(charge.directory()).willReturn(new ClientDirectory(true, List.of(
				new ClientDirectory.Client(1L, "DEMO", "Demo Client", true),
				new ClientDirectory.Client(5L, "DEMO2", "Demo Client new", true)), null));
		service.reset(ADMIN);
		jdbc.sql("delete from outbox_event").update();
	}

	private static UserRequest request(String username, String email, String employeeId, String roleId, boolean all, List<String> codes) {
		return new UserRequest(username, "Test", "User", email, employeeId, "Billing Office", roleId, all, codes);
	}

	private static Actor actorWith(String id, String name, List<String> permissions, List<String> clients) {
		return new Actor(id, name, Set.copyOf(permissions), clients == null, clients == null ? List.of() : clients);
	}

	private List<String> outbox() {
		return jdbc.sql("select message from outbox_event order by occurred_at").query(String.class).list();
	}

	private Reason failureOf(Runnable signIn) {
		try {
			signIn.run();
		} catch (AuthenticationFailedException e) {
			return e.reason();
		}
		throw new AssertionError("expected sign-in to fail");
	}

	private static HttpStatus statusOf(Throwable t) {
		return ((ApiException) t).status();
	}

	// ------------------------------------------------------------ access

	@Test
	void accessReportsPermissionsAndClientScope() {
		UserAccess admin = service.accessFor("ADMIN").orElseThrow();
		assertThat(admin.permissions()).containsExactlyElementsOf(ALL);
		assertThat(admin.allClients()).isTrue();

		UserAccess biller = service.accessFor("dchen").orElseThrow();
		assertThat(biller.roleName()).isEqualTo("Billing / Claims");
		assertThat(biller.allClients()).isFalse();
		assertThat(biller.clients()).containsExactly("DEMO", "DEMO2");

		UserAccess inactive = service.accessFor("smartinez").orElseThrow();
		assertThat(inactive.active()).isFalse();
		assertThat(inactive.permissions()).isEmpty();
		assertThat(inactive.clients()).isEmpty();

		assertThat(service.accessFor("nobody")).isEmpty();
	}

	@Test
	void actorResolutionForTheGateway() {
		var actor = service.actor("u-1002").orElseThrow();
		assertThat(actor.name()).isEqualTo("Marcus Johnson");
		assertThat(actor.permissions()).contains("patient.edit");
		assertThat(actor.clients()).containsExactly("DEMO");
		assertThat(service.actor("u-1007").orElseThrow().active()).isFalse();
		assertThat(service.actor("nope")).isEmpty();
	}

	// ------------------------------------------------------------ users

	@Test
	void createNormalizesAndAudits() {
		service.create(ADMIN, request("  New.Biller ", "NEW.BILLER@RCMHEALTH.COM", "emp-2001", "biller", false, List.of(" demo2", "DEMO", "demo")));

		UserAccess access = service.accessFor("new.biller").orElseThrow();
		assertThat(access.clients()).containsExactly("DEMO", "DEMO2");
		assertThat(service.list()).anySatisfy(u -> {
			assertThat(u.email()).isEqualTo("new.biller@rcmhealth.com");
			assertThat(u.employeeId()).isEqualTo("EMP-2001");
		});
		assertThat(outbox()).containsExactly("Created user Test User as Billing / Claims with access to DEMO, DEMO2");
	}

	@Test
	void createRejectsDuplicatesMissingClientsAndUnknownCodes() {
		assertThatThrownBy(() -> service.create(ADMIN, request("admin", "priya.raman@rcmhealth.com", "EMP-1001", "biller", true, null)))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fieldErrors()).containsKeys("username", "email", "employeeId"));
		assertThatThrownBy(() -> service.create(ADMIN, request("none", "none@rcmhealth.com", "EMP-4002", "coder", false, List.of())))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fieldErrors()).containsKey("clientCodes"));
		assertThatThrownBy(() -> service.create(ADMIN, request("unknown", "unknown@rcmhealth.com", "EMP-4003", "coder", false, List.of("NOPE"))))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fieldErrors().get("clientCodes")).contains("NOPE"));
		assertThatThrownBy(() -> service.create(ADMIN, request("badrole", "br@rcmhealth.com", "EMP-4004", "ghost", true, null)))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fieldErrors()).containsKey("roleId"));

		// While RCM Charge is unreachable, codes can't be checked and are accepted.
		given(charge.directory()).willReturn(ClientDirectory.unavailable("down"));
		service.create(ADMIN, request("unknown", "unknown@rcmhealth.com", "EMP-4003", "coder", false, List.of("NOPE")));
		assertThat(service.accessFor("unknown").orElseThrow().clients()).containsExactly("NOPE");
	}

	@Test
	void mutationsRequirePermissions() {
		Actor registration = actorWith("u-1002", "Marcus Johnson", List.of("patient.view"), List.of("DEMO"));
		assertThatThrownBy(() -> service.create(registration, request("x.user", "x@rcmhealth.com", "EMP-3001", "biller", true, null)))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.FORBIDDEN));
		assertThatThrownBy(() -> service.reset(registration))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.FORBIDDEN));
	}

	@Test
	void selfAndLastAdminProtections() {
		assertThatThrownBy(() -> service.toggleStatus(ADMIN, "u-1001")).satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.CONFLICT));
		assertThatThrownBy(() -> service.delete(ADMIN, "u-1001")).satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.CONFLICT));

		Actor otherAdmin = new Actor("u-1003", "Elena Rodriguez", Set.copyOf(ALL), true, List.of());
		UserRequest demote = new UserRequest("admin", "Priya", "Raman", "priya.raman@rcmhealth.com", "EMP-1001", "Administration", "coder", true, null);
		assertThatThrownBy(() -> service.update(otherAdmin, "u-1001", demote))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).contains("At least one active Admin"));
		assertThatThrownBy(() -> service.toggleStatus(otherAdmin, "u-1001"))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).isEqualTo("The last active Admin cannot be deactivated."));
	}

	@Test
	void changingRoleOrClientsRequiresRolesManageAndIsAudited() {
		Actor editor = actorWith("u-1002", "Marcus Johnson", List.of("users.view", "users.edit"), null);
		UserRequest narrowed = new UserRequest("dchen", "David", "Chen", "david.chen@rcmhealth.com", "EMP-1004", "Billing Office", "biller", false, List.of("DEMO"));
		assertThatThrownBy(() -> service.update(editor, "u-1004", narrowed))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.FORBIDDEN));

		service.update(ADMIN, "u-1004", narrowed);
		assertThat(service.accessFor("dchen").orElseThrow().clients()).containsExactly("DEMO");
		assertThat(outbox()).containsExactly("Changed David Chen's client access from DEMO, DEMO2 to DEMO");

		service.toggleStatus(ADMIN, "u-1004");
		assertThat(service.accessFor("dchen").orElseThrow().active()).isFalse();
		assertThat(outbox()).last().isEqualTo("Deactivated David Chen");
	}

	// ------------------------------------------------------------ passwords and sign-in

	@Test
	void passwordsAreStoredOnlyAsBcryptHashes() throws Exception {
		String password = "correct horse battery";
		service.setPassword(ADMIN, "u-1002", new PasswordRequest(password));

		String stored = jdbc.sql("select password_hash from app_user where id = 'u-1002'").query(String.class).single();
		assertThat(stored).startsWith("{bcrypt}$2a$12$").doesNotContain(password);
		String json = JsonMapper.builder().build().writeValueAsString(service.list());
		assertThat(json).doesNotContain("bcrypt").doesNotContain("passwordHash").contains("\"hasPassword\":true");
		assertThat(outbox()).containsExactly("Set password for Marcus Johnson");

		assertThat(service.authenticate(" MJohnson ", password).clients()).containsExactly("DEMO");
	}

	@Test
	void passwordRulesAndPrivilegeCheck() {
		for (String bad : new String[] { "", "short", "x".repeat(73), "            ", "my-mjohnson-pass" }) {
			assertThatThrownBy(() -> service.setPassword(ADMIN, "u-1002", new PasswordRequest(bad)))
					.as("password %s", bad)
					.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fieldErrors()).containsKey("password"));
		}
		Actor editor = actorWith("u-1002", "Marcus Johnson", List.of("users.view", "users.edit", "patient.view"), List.of("DEMO"));
		assertThatThrownBy(() -> service.setPassword(editor, "u-1001", new PasswordRequest("takeover password 1")))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.FORBIDDEN));
		service.setPassword(editor, "u-1002", new PasswordRequest("my own new password"));
	}

	@Test
	void signInFailureReasons() {
		service.setPassword(ADMIN, "u-1002", new PasswordRequest("violet harbor lantern"));
		service.setPassword(ADMIN, "u-1007", new PasswordRequest("inactive user secret"));

		assertThat(failureOf(() -> service.authenticate("mjohnson", "wrong password here"))).isEqualTo(Reason.INVALID_CREDENTIALS);
		assertThat(failureOf(() -> service.authenticate("nobody", "whatever password"))).isEqualTo(Reason.INVALID_CREDENTIALS);
		assertThat(failureOf(() -> service.authenticate("mjohnson", null))).isEqualTo(Reason.INVALID_CREDENTIALS);
		assertThat(failureOf(() -> service.authenticate("dchen", "any password at all"))).isEqualTo(Reason.NO_PASSWORD);
		assertThat(failureOf(() -> service.authenticate("smartinez", "wrong password here"))).isEqualTo(Reason.INVALID_CREDENTIALS);
		assertThat(failureOf(() -> service.authenticate("smartinez", "inactive user secret"))).isEqualTo(Reason.INACTIVE);
	}

	@Test
	void lockoutAfterFiveFailuresSharedThroughTheDatabase() {
		service.setPassword(ADMIN, "u-1002", new PasswordRequest("violet harbor lantern"));
		for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
			failureOf(() -> service.authenticate("mjohnson", "guess guess guess"));
		}
		assertThatThrownBy(() -> service.authenticate("MJOHNSON", "violet harbor lantern"))
				.isInstanceOfSatisfying(AuthenticationFailedException.class, e -> {
					assertThat(e.reason()).isEqualTo(Reason.LOCKED);
					assertThat(e.retryAfterSeconds()).isBetween(1L, LoginThrottle.LOCK_DURATION.toSeconds());
				});
		// Attempts while locked aren't counted; once the lock time passes, the right password works.
		jdbc.sql("update login_throttle set locked_until = ? where username = 'mjohnson'")
				.param(Timestamp.from(Instant.now().minusSeconds(1))).update();
		assertThat(service.authenticate("mjohnson", "violet harbor lantern").username()).isEqualTo("mjohnson");
	}

	@Test
	void noPasswordNeverLocksAndSettingAPasswordClearsALock() {
		for (int i = 0; i < LoginThrottle.MAX_FAILURES * 2; i++) {
			assertThat(failureOf(() -> service.authenticate("admin", "local charge password"))).isEqualTo(Reason.NO_PASSWORD);
		}
		service.setPassword(ADMIN, "u-1002", new PasswordRequest("violet harbor lantern"));
		for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
			failureOf(() -> service.authenticate("mjohnson", "guess guess guess"));
		}
		assertThat(failureOf(() -> service.authenticate("mjohnson", "violet harbor lantern"))).isEqualTo(Reason.LOCKED);
		service.setPassword(ADMIN, "u-1002", new PasswordRequest("a fresh replacement password"));
		assertThat(service.authenticate("mjohnson", "a fresh replacement password").username()).isEqualTo("mjohnson");
	}

	@Test
	void authenticateHttpContract() throws Exception {
		for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
			mvc.perform(post("/api/access/authenticate").header(InternalTokenFilter.HEADER, "test-token")
					.contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"ghost\",\"password\":\"guess guess\"}"))
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.code").value("invalid_credentials"))
					.andExpect(jsonPath("$.message").value("Invalid username or password."));
		}
		mvc.perform(post("/api/access/authenticate").header(InternalTokenFilter.HEADER, "test-token")
				.contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"ghost\",\"password\":\"guess guess\"}"))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("locked"))
				.andExpect(header().exists("Retry-After"));
	}

	// ------------------------------------------------------------ migration

	@Test
	void legacyImportKeepsHashesAndGivesOldUsersAllClients() throws Exception {
		var file = java.nio.file.Files.createTempFile("access-store", ".json");
		java.nio.file.Files.writeString(file, """
				{"users":[
				 {"id":"u-1","username":"legacy","firstName":"Leg","lastName":"Acy","email":"l@x.com","employeeId":"EMP-0001",
				  "department":"Finance","roleId":"finance","status":"Active","createdAt":"2026-01-01T00:00:00Z","online":false},
				 {"id":"u-2","username":"scoped","firstName":"Sco","lastName":"Ped","email":"s@x.com","employeeId":"EMP-0002",
				  "department":"Finance","roleId":"finance","status":"Active","createdAt":"2026-01-01T00:00:00Z","online":false,
				  "allClients":false,"clientCodes":["DEMO"],"passwordHash":"{bcrypt}$2a$12$abc","passwordChangedAt":"2026-10-03T13:15:43Z"}],
				 "roles":[],"activity":[]}""");
		var users = IdentityServiceApplication.readLegacyUsers(JsonMapper.builder().build(), file.toString());
		assertThat(users.get(0).allClients()).isTrue();
		assertThat(users.get(0).passwordHash()).isNull();
		assertThat(users.get(1).allClients()).isFalse();
		assertThat(users.get(1).clientCodes()).containsExactly("DEMO");
		assertThat(users.get(1).passwordHash()).isEqualTo("{bcrypt}$2a$12$abc");
		assertThat(users.get(1).passwordChangedAt()).isEqualTo(Instant.parse("2026-10-03T13:15:43Z"));
	}
}
