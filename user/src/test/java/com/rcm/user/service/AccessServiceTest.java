package com.rcm.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;

import com.rcm.user.config.AccessProperties;
import com.rcm.user.model.AccessState;
import com.rcm.user.model.ClientDirectory;
import com.rcm.user.model.PasswordRequest;
import com.rcm.user.model.UserAccess;
import com.rcm.user.model.UserRequest;

import tools.jackson.databind.json.JsonMapper;

class AccessServiceTest {

	private static final String ADMIN = SeedData.SEED_ADMIN_ID;
	private static final String REGISTRATION_USER = "u-1002";

	@TempDir
	Path dir;

	private AccessService service;

	/** What RCM Charge returns; tests swap in an unavailable directory to simulate an outage. */
	private ClientDirectory directory = new ClientDirectory(true, List.of(
			new ClientDirectory.Client(1L, "DEMO", "Demo Client", true),
			new ClientDirectory.Client(5L, "DEMO2", "Demo Client new", true)), null);

	@BeforeEach
	void setUp() {
		service = newService();
	}

	private AccessService newService() {
		return new AccessService(JsonMapper.builder().build(), new AccessProperties("key", dir.resolve("store.json").toString()),
				() -> directory);
	}

	private static UserRequest request(String username, String email, String employeeId, String roleId) {
		return new UserRequest(username, "Test", "User", email, employeeId, "Billing Office", roleId, true, List.of());
	}

	private static UserRequest withClients(UserRequest r, List<String> codes) {
		return new UserRequest(r.username(), r.firstName(), r.lastName(), r.email(), r.employeeId(), r.department(), r.roleId(),
				false, codes);
	}

	private static boolean signsIn(AccessService s, String username, String password) {
		try {
			s.authenticate(username, password);
			return true;
		} catch (AuthenticationFailedException e) {
			return false;
		}
	}

	private static AuthenticationFailedException.Reason failureOf(Runnable signIn) {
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

	@Test
	void accessForAdminReturnsAllPermissions() {
		UserAccess access = service.accessFor("ADMIN").orElseThrow();
		assertThat(access.username()).isEqualTo("admin");
		assertThat(access.active()).isTrue();
		assertThat(access.roleId()).isEqualTo("admin");
		assertThat(access.roleName()).isEqualTo("Admin User");
		assertThat(access.permissions()).containsExactlyElementsOf(PermissionCatalog.ALL_IDS)
				.contains("encounter.view", "encounter.qa.release", "dictionary.edit", "hl7.view");
	}

	@Test
	void accessForUnknownUserIsEmpty() {
		assertThat(service.accessFor("nobody")).isEmpty();
	}

	@Test
	void inactiveUserHasNoPermissions() {
		UserAccess access = service.accessFor("smartinez").orElseThrow();
		assertThat(access.active()).isFalse();
		assertThat(access.permissions()).isEmpty();
	}

	@Test
	void createUserNormalizesAndPersists() {
		service.createUser(ADMIN, request("  New.Biller ", "NEW.BILLER@RCMHEALTH.COM", "emp-2001", "biller"));

		UserAccess access = newService().accessFor("new.biller").orElseThrow();
		assertThat(access.roleId()).isEqualTo("biller");
		assertThat(newService().state().users())
				.anySatisfy(u -> {
					assertThat(u.email()).isEqualTo("new.biller@rcmhealth.com");
					assertThat(u.employeeId()).isEqualTo("EMP-2001");
				});
	}

	@Test
	void createUserRejectsDuplicatesWithFieldErrors() {
		assertThatThrownBy(() -> service.createUser(ADMIN, request("admin", "priya.raman@rcmhealth.com", "EMP-1001", "biller")))
				.isInstanceOfSatisfying(ApiException.class, e -> {
					assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST);
					assertThat(e.fieldErrors()).containsKeys("username", "email", "employeeId");
				});
	}

	@Test
	void mutationsRequirePermission() {
		assertThatThrownBy(() -> service.createUser(REGISTRATION_USER, request("x.user", "x@rcmhealth.com", "EMP-3001", "biller")))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.FORBIDDEN));
		assertThatThrownBy(() -> service.updateRolePermissions(REGISTRATION_USER, Map.of()))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.FORBIDDEN));
		assertThatThrownBy(() -> service.toggleStatus(null, REGISTRATION_USER))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.UNAUTHORIZED));
	}

	@Test
	void cannotDeactivateOrDeleteSelfOrLastAdmin() {
		assertThatThrownBy(() -> service.toggleStatus(ADMIN, ADMIN)).satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.CONFLICT));
		assertThatThrownBy(() -> service.deleteUser(ADMIN, ADMIN)).satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.CONFLICT));

		UserRequest demote = new UserRequest("admin", "Priya", "Raman", "priya.raman@rcmhealth.com", "EMP-1001", "Administration", "coder",
				true, List.of());
		assertThatThrownBy(() -> service.updateUser(ADMIN, ADMIN, demote))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.CONFLICT));
	}

	@Test
	void rolePermissionUpdatesApplyToAccessAndSkipLockedRoles() {
		AccessState state = service.updateRolePermissions(ADMIN, Map.of(
				"biller", List.of("reports.export", "patient.view"),
				"admin", List.of()));

		assertThat(service.accessFor("dchen").orElseThrow().permissions()).containsExactly("patient.view", "reports.export");
		assertThat(service.accessFor("admin").orElseThrow().permissions()).hasSize(PermissionCatalog.ALL_IDS.size());
		assertThat(state.activity().getFirst().message()).startsWith("Updated permissions for Billing / Claims");
	}

	@Test
	void rolePermissionUpdatesRejectUnknownIds() {
		assertThatThrownBy(() -> service.updateRolePermissions(ADMIN, Map.of("biller", List.of("made.up"))))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.BAD_REQUEST));
	}

	@Test
	void accessReportsClientScope() {
		UserAccess admin = service.accessFor("admin").orElseThrow();
		assertThat(admin.allClients()).isTrue();
		assertThat(admin.clients()).isEmpty();

		UserAccess biller = service.accessFor("dchen").orElseThrow();
		assertThat(biller.allClients()).isFalse();
		assertThat(biller.clients()).containsExactly("DEMO", "DEMO2");

		UserAccess inactive = service.accessFor("smartinez").orElseThrow();
		assertThat(inactive.allClients()).isFalse();
		assertThat(inactive.clients()).isEmpty();
	}

	@Test
	void createUserWithSpecificClientsNormalizesCodes() {
		service.createUser(ADMIN, withClients(request("scoped", "scoped@rcmhealth.com", "EMP-4001", "coder"), List.of(" demo2", "DEMO", "demo")));

		UserAccess access = service.accessFor("scoped").orElseThrow();
		assertThat(access.allClients()).isFalse();
		assertThat(access.clients()).containsExactly("DEMO", "DEMO2");
		assertThat(service.state().activity().getFirst().message()).endsWith("with access to DEMO, DEMO2");
	}

	@Test
	void clientSelectionIsRequiredAndValidatedAgainstCharge() {
		UserRequest none = withClients(request("none", "none@rcmhealth.com", "EMP-4002", "coder"), List.of());
		assertThatThrownBy(() -> service.createUser(ADMIN, none))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fieldErrors()).containsKey("clientCodes"));

		UserRequest unknown = withClients(request("unknown", "unknown@rcmhealth.com", "EMP-4003", "coder"), List.of("NOPE"));
		assertThatThrownBy(() -> service.createUser(ADMIN, unknown))
				.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fieldErrors().get("clientCodes")).contains("NOPE"));

		// While Charge is unreachable, codes can't be checked and are accepted.
		directory = ClientDirectory.unavailable("down");
		service.createUser(ADMIN, unknown);
		assertThat(service.accessFor("unknown").orElseThrow().clients()).containsExactly("NOPE");
	}

	@Test
	void changingClientAccessRequiresRolesManageAndIsAudited() {
		// Give the registration role users.edit but not roles.manage.
		service.updateRolePermissions(ADMIN, Map.of("registration", List.of("users.view", "users.edit", "patient.view")));
		AccessState state = service.state();
		var dchen = state.users().stream().filter(u -> u.username().equals("dchen")).findFirst().orElseThrow();
		UserRequest narrowed = withClients(new UserRequest(dchen.username(), dchen.firstName(), dchen.lastName(), dchen.email(),
				dchen.employeeId(), dchen.department(), dchen.roleId(), false, List.of()), List.of("DEMO"));

		assertThatThrownBy(() -> service.updateUser(REGISTRATION_USER, dchen.id(), narrowed))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.FORBIDDEN));

		AccessState after = service.updateUser(ADMIN, dchen.id(), narrowed);
		assertThat(service.accessFor("dchen").orElseThrow().clients()).containsExactly("DEMO");
		assertThat(after.activity().getFirst().message()).isEqualTo("Changed David Chen's client access from DEMO, DEMO2 to DEMO");
	}

	@Test
	void unreadableDataFileIsBackedUpNotOverwritten() throws Exception {
		Path store = dir.resolve("store.json");
		java.nio.file.Files.writeString(store, "{ not json");

		newService();

		try (var files = java.nio.file.Files.list(dir)) {
			Path backup = files.filter(p -> p.getFileName().toString().startsWith("store.json.unreadable-")).findFirst().orElseThrow();
			assertThat(java.nio.file.Files.readString(backup)).isEqualTo("{ not json");
		}
		assertThat(newService().accessFor("admin")).isPresent();
	}

	@Test
	void usersSavedBeforeClientAccessKeepAllClients() throws Exception {
		java.nio.file.Files.writeString(dir.resolve("store.json"), """
				{"users":[{"id":"u-1","username":"legacy","firstName":"Leg","lastName":"Acy","email":"l@x.com","employeeId":"EMP-0001",
				"department":"Finance","roleId":"finance","status":"Active","createdAt":"2026-01-01T00:00:00Z","online":false}],
				"roles":[{"id":"finance","name":"Financial Analyst","description":"d","color":"green","permissions":["reports.view"],
				"restrictions":[],"locked":false}],"activity":[]}
				""");
		UserAccess access = newService().accessFor("legacy").orElseThrow();
		assertThat(access.allClients()).isTrue();
		assertThat(access.permissions()).containsExactly("reports.view");
	}

	@Test
	void setPasswordStoresOnlyABcryptHash() throws Exception {
		String password = "correct horse battery";
		AccessState state = service.setPassword(ADMIN, "u-1002", new PasswordRequest(password));

		String file = java.nio.file.Files.readString(dir.resolve("store.json"));
		assertThat(file).contains("{bcrypt}$2a$12$").doesNotContain(password);
		assertThat(signsIn(service, "mjohnson", password)).isTrue();
		assertThat(signsIn(service, "mjohnson", "wrong password!!")).isFalse();
		assertThat(state.activity().getFirst().message()).isEqualTo("Set password for Marcus Johnson");

		// The API state exposes only whether a password exists, never the hash.
		String json = JsonMapper.builder().build().writeValueAsString(state);
		assertThat(json).doesNotContain("bcrypt").doesNotContain("passwordHash");
		assertThat(state.users()).anySatisfy(u -> {
			assertThat(u.username()).isEqualTo("mjohnson");
			assertThat(u.hasPassword()).isTrue();
			assertThat(u.passwordChangedAt()).isNotNull();
		});

		// The hash survives a restart, and a second set is logged as a change.
		AccessService reloaded = newService();
		assertThat(signsIn(reloaded, "MJohnson", password)).isTrue();
		assertThat(reloaded.setPassword(ADMIN, "u-1002", new PasswordRequest("another long passphrase")).activity().getFirst().message())
				.isEqualTo("Changed password for Marcus Johnson");
	}

	@Test
	void passwordRulesAreEnforced() {
		for (String bad : new String[] { "", "short", "x".repeat(73), "            ", "my-mjohnson-pass" }) {
			assertThatThrownBy(() -> service.setPassword(ADMIN, "u-1002", new PasswordRequest(bad)))
					.as("password %s", bad)
					.isInstanceOfSatisfying(ApiException.class, e -> {
						assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST);
						assertThat(e.fieldErrors()).containsKey("password");
					});
		}
	}

	@Test
	void inactiveUsersNeverMatchAPassword() {
		service.setPassword(ADMIN, "u-1007", new PasswordRequest("a perfectly fine password"));
		assertThat(signsIn(service, "smartinez", "a perfectly fine password")).isFalse();
	}

	@Test
	void cannotSetPasswordOfAMorePrivilegedUser() {
		// Registration staff can edit users but lack admin permissions and only see DEMO.
		service.updateRolePermissions(ADMIN, Map.of("registration", List.of("users.view", "users.edit", "patient.view")));

		assertThatThrownBy(() -> service.setPassword(REGISTRATION_USER, ADMIN, new PasswordRequest("takeover password 1")))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.FORBIDDEN));
		assertThat(signsIn(service, "admin", "takeover password 1")).isFalse();

		// Setting your own password is always allowed with users.edit.
		service.setPassword(REGISTRATION_USER, REGISTRATION_USER, new PasswordRequest("my own new password"));
		assertThat(signsIn(service, "mjohnson", "my own new password")).isTrue();
	}

	@Test
	void setPasswordRequiresEditPermission() {
		assertThatThrownBy(() -> service.setPassword(REGISTRATION_USER, REGISTRATION_USER, new PasswordRequest("my own new password")))
				.satisfies(t -> assertThat(statusOf(t)).isEqualTo(HttpStatus.FORBIDDEN));
	}

	@Test
	void authenticateReturnsAccessForValidCredentials() {
		service.setPassword(ADMIN, "u-1002", new PasswordRequest("violet harbor lantern"));

		UserAccess access = service.authenticate(" MJohnson ", "violet harbor lantern");
		assertThat(access.username()).isEqualTo("mjohnson");
		assertThat(access.roleId()).isEqualTo("registration");
		assertThat(access.clients()).containsExactly("DEMO");
	}

	@Test
	void authenticateFailureReasons() {
		service.setPassword(ADMIN, "u-1002", new PasswordRequest("violet harbor lantern"));
		service.setPassword(ADMIN, "u-1007", new PasswordRequest("inactive user secret"));

		assertThat(failureOf(() -> service.authenticate("mjohnson", "wrong password here"))).isEqualTo(AuthenticationFailedException.Reason.INVALID_CREDENTIALS);
		assertThat(failureOf(() -> service.authenticate("nobody", "whatever password"))).isEqualTo(AuthenticationFailedException.Reason.INVALID_CREDENTIALS);
		assertThat(failureOf(() -> service.authenticate("mjohnson", null))).isEqualTo(AuthenticationFailedException.Reason.INVALID_CREDENTIALS);
		assertThat(failureOf(() -> service.authenticate("dchen", "any password at all"))).isEqualTo(AuthenticationFailedException.Reason.NO_PASSWORD);
		// Inactive is only revealed with the right password.
		assertThat(failureOf(() -> service.authenticate("smartinez", "wrong password here"))).isEqualTo(AuthenticationFailedException.Reason.INVALID_CREDENTIALS);
		assertThat(failureOf(() -> service.authenticate("smartinez", "inactive user secret"))).isEqualTo(AuthenticationFailedException.Reason.INACTIVE);
	}

	@Test
	void fiveFailuresLockTheUsernameEvenForTheRightPassword() {
		service.setPassword(ADMIN, "u-1002", new PasswordRequest("violet harbor lantern"));
		for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
			assertThat(failureOf(() -> service.authenticate("mjohnson", "guess guess guess"))).isEqualTo(AuthenticationFailedException.Reason.INVALID_CREDENTIALS);
		}
		assertThatThrownBy(() -> service.authenticate("MJOHNSON", "violet harbor lantern"))
				.isInstanceOfSatisfying(AuthenticationFailedException.class, e -> {
					assertThat(e.reason()).isEqualTo(AuthenticationFailedException.Reason.LOCKED);
					assertThat(e.retryAfterSeconds()).isBetween(1L, LoginThrottle.LOCK_DURATION.toSeconds());
				});
		// Other usernames are unaffected; unknown usernames lock the same way, so locks don't reveal real accounts.
		assertThat(signsIn(service, "admin", "x")).isFalse();
		for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
			failureOf(() -> service.authenticate("ghost.user", "guess guess guess"));
		}
		assertThat(failureOf(() -> service.authenticate("ghost.user", "guess guess guess"))).isEqualTo(AuthenticationFailedException.Reason.LOCKED);
	}

	@Test
	void successResetsTheFailureCount() {
		service.setPassword(ADMIN, "u-1002", new PasswordRequest("violet harbor lantern"));
		for (int i = 0; i < LoginThrottle.MAX_FAILURES - 1; i++) {
			failureOf(() -> service.authenticate("mjohnson", "guess guess guess"));
		}
		assertThat(signsIn(service, "mjohnson", "violet harbor lantern")).isTrue();
		failureOf(() -> service.authenticate("mjohnson", "guess guess guess"));
		assertThat(signsIn(service, "mjohnson", "violet harbor lantern")).isTrue();
	}

	@Test
	void noPasswordAnswersNeverLockTheAccount() {
		for (int i = 0; i < LoginThrottle.MAX_FAILURES * 2; i++) {
			assertThat(failureOf(() -> service.authenticate("admin", "local charge password"))).isEqualTo(AuthenticationFailedException.Reason.NO_PASSWORD);
		}
		service.setPassword(ADMIN, ADMIN, new PasswordRequest("a brand new secret phrase"));
		assertThat(signsIn(service, "admin", "a brand new secret phrase")).isTrue();
	}

	@Test
	void settingAPasswordClearsAnExistingLock() {
		service.setPassword(ADMIN, "u-1002", new PasswordRequest("violet harbor lantern"));
		for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
			failureOf(() -> service.authenticate("mjohnson", "guess guess guess"));
		}
		assertThat(failureOf(() -> service.authenticate("mjohnson", "violet harbor lantern"))).isEqualTo(AuthenticationFailedException.Reason.LOCKED);

		service.setPassword(ADMIN, "u-1002", new PasswordRequest("a fresh replacement password"));
		assertThat(signsIn(service, "mjohnson", "a fresh replacement password")).isTrue();
	}

	@Test
	void attemptsDuringALockDoNotExtendIt() {
		java.util.concurrent.atomic.AtomicReference<Instant> now = new java.util.concurrent.atomic.AtomicReference<>(Instant.parse("2026-10-03T13:00:00Z"));
		LoginThrottle throttle = new LoginThrottle(new java.time.Clock() {
			@Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
			@Override public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
			@Override public Instant instant() { return now.get(); }
		});
		for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) throttle.recordFailure("admin");
		Instant lockedAt = now.get();

		now.set(lockedAt.plus(java.time.Duration.ofMinutes(10)));
		assertThatThrownBy(() -> throttle.checkNotLocked("admin")).isInstanceOf(AuthenticationFailedException.class);
		assertThatThrownBy(() -> throttle.checkNotLocked("admin")).isInstanceOf(AuthenticationFailedException.class);

		now.set(lockedAt.plus(LoginThrottle.LOCK_DURATION).plusSeconds(1));
		throttle.checkNotLocked("admin"); // lock expired on schedule despite the refused attempts
	}
}
