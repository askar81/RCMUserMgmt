package com.rcm.user.service;

import static com.rcm.user.service.PermissionCatalog.ROLES_MANAGE;
import static com.rcm.user.service.PermissionCatalog.SYSTEM_CONFIGURE;
import static com.rcm.user.service.PermissionCatalog.USERS_CREATE;
import static com.rcm.user.service.PermissionCatalog.USERS_DELETE;
import static com.rcm.user.service.PermissionCatalog.USERS_EDIT;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.rcm.user.config.AccessProperties;
import com.rcm.user.model.AccessState;
import com.rcm.user.model.ActivityEntry;
import com.rcm.user.model.AppUser;
import com.rcm.user.model.ClientDirectory;
import com.rcm.user.model.PasswordRequest;
import com.rcm.user.model.Role;
import com.rcm.user.model.UserAccess;
import com.rcm.user.model.UserRequest;
import com.rcm.user.model.UserView;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Source of truth for users, roles and the audit log. State is held in memory, guarded by this
 * object's monitor, and written to a JSON file after every change.
 */
@Service
public class AccessService {

	private static final Logger log = LoggerFactory.getLogger(AccessService.class);

	private static final int MAX_ACTIVITY = 200;
	private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
	private static final Pattern EMPLOYEE_ID = Pattern.compile("^EMP-\\d{4,6}$");
	private static final Pattern USERNAME = Pattern.compile("^[a-z0-9._-]{3,32}$");
	/** BCrypt only uses the first 72 bytes of input, so longer passwords would be silently truncated. */
	private static final int PASSWORD_MAX_BYTES = 72;
	private static final int PASSWORD_MIN_LENGTH = 12;

	private static final Pattern NAME = Pattern.compile("^\\p{L}[\\p{L}'’ .-]*$");

	/** What is persisted to disk. The permission catalog and departments always come from code. */
	record StoredState(List<AppUser> users, List<Role> roles, List<ActivityEntry> activity) {
	}

	private final JsonMapper json;
	private final Path dataFile;
	private final ClientCatalog clientCatalog;
	/**
	 * Stores hashes as {@code {bcrypt}$2a$12$...}. The {@code {id}} prefix is Spring Security's standard
	 * format, so another Spring app (e.g. RCM Charge) can verify these hashes, and the algorithm can be
	 * upgraded later without invalidating existing passwords.
	 */
	private final PasswordEncoder passwordEncoder =
			new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(12)));

	/** Compared against when a user has no hash, so failures take the same time whether or not the user exists. */
	private static final String DUMMY_HASH = "{bcrypt}" + new BCryptPasswordEncoder(12).encode("timing-equalizer");

	private final LoginThrottle loginThrottle = new LoginThrottle(Clock.systemUTC());

	private List<AppUser> users;
	private List<Role> roles;
	private List<ActivityEntry> activity;

	public AccessService(JsonMapper json, AccessProperties props, ClientCatalog clientCatalog) {
		// Files written by older versions lack newer fields (e.g. allClients); default them instead of failing.
		this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
		this.dataFile = Path.of(props.dataFile());
		this.clientCatalog = clientCatalog;
		load();
	}

	// ------------------------------------------------------------------ reads

	public synchronized AccessState state() {
		return new AccessState(users.stream().map(UserView::of).toList(), List.copyOf(roles), PermissionCatalog.ALL, SeedData.DEPARTMENTS,
				List.copyOf(activity));
	}

	/** Clients that can be granted, from RCM Charge. Not synchronized: it may call Charge over HTTP. */
	public ClientDirectory clients() {
		return clientCatalog.directory();
	}

	/** Effective access for a username (case-insensitive). Inactive users get no permissions and no clients. */
	public synchronized Optional<UserAccess> accessFor(String username) {
		return users.stream()
				.filter(u -> u.username().equalsIgnoreCase(username.trim()))
				.findFirst()
				.map(u -> {
					Optional<Role> role = findRole(u.roleId());
					boolean active = u.isActive();
					List<String> perms = active ? role.map(Role::permissions).orElse(List.of()) : List.of();
					return new UserAccess(u.username(), active, u.roleId(), role.map(Role::name).orElse(null), perms,
							active && u.allClients(), active && !u.allClients() ? u.clientCodes() : List.of());
				});
	}

	// -------------------------------------------------------------- mutations

	public AccessState createUser(String actorId, UserRequest request) {
		ClientDirectory directory = clientCatalog.directory();
		synchronized (this) {
			return createUser(actorId, request, directory);
		}
	}

	private AccessState createUser(String actorId, UserRequest request, ClientDirectory directory) {
		AppUser actor = requireActor(actorId, USERS_CREATE);
		StoredState before = snapshot();
		UserRequest r = request.normalized();
		validate(r, null, directory);
		AppUser user = new AppUser("u-" + UUID.randomUUID().toString().substring(0, 8), r.username(), r.firstName(),
				r.lastName(), r.email(), r.employeeId(), r.department(), r.roleId(), AppUser.ACTIVE, Instant.now(), false,
				r.grantsAllClients(), r.clientCodes(), null, null);
		users.addFirst(user);
		record(actor, "user_created", "Created user " + user.fullName() + " as " + roleName(user.roleId()) + " with access to "
				+ user.clientScope());
		return commit(before);
	}

	public AccessState updateUser(String actorId, String id, UserRequest request) {
		ClientDirectory directory = clientCatalog.directory();
		synchronized (this) {
			return updateUser(actorId, id, request, directory);
		}
	}

	private AccessState updateUser(String actorId, String id, UserRequest request, ClientDirectory directory) {
		AppUser actor = requireActor(actorId, USERS_EDIT);
		StoredState before = snapshot();
		AppUser existing = requireUser(id);
		UserRequest r = request.normalized();
		validate(r, id, directory);

		boolean roleChanged = !existing.roleId().equals(r.roleId());
		if (roleChanged) {
			requirePermission(actor, ROLES_MANAGE, "Changing a user's role requires the Assign Roles & Permissions permission.");
			if (!SeedData.ADMIN_ROLE_ID.equals(r.roleId()) && isLastActiveAdmin(existing)) {
				throw ApiException.conflict("At least one active Admin is required. Assign another Admin first.");
			}
		}
		AppUser updated = existing.withProfile(r);
		boolean clientsChanged = !existing.sameClientScope(updated);
		if (clientsChanged) {
			requirePermission(actor, ROLES_MANAGE, "Changing client access requires the Assign Roles & Permissions permission.");
		}
		replaceUser(updated);
		if (roleChanged) {
			record(actor, "role_assigned", "Changed " + updated.fullName() + "'s role from " + roleName(existing.roleId())
					+ " to " + roleName(updated.roleId()));
		}
		if (clientsChanged) {
			record(actor, "clients_changed", "Changed " + updated.fullName() + "'s client access from "
					+ existing.clientScope() + " to " + updated.clientScope());
		}
		if (!roleChanged && !clientsChanged) {
			record(actor, "user_updated", "Updated profile for " + updated.fullName());
		}
		return commit(before);
	}

	/**
	 * Sets or replaces a user's password. Only the BCrypt hash is stored; the plain text is never
	 * persisted, logged or returned. Hashing runs outside the lock because it is deliberately slow.
	 */
	public AccessState setPassword(String actorId, String id, PasswordRequest request) {
		String password = request == null ? null : request.password();
		checkPasswordShape(password);
		String hash = passwordEncoder.encode(password);
		synchronized (this) {
			AppUser actor = requireActor(actorId, USERS_EDIT);
			StoredState before = snapshot();
			AppUser target = requireUser(id);
			if (!actor.id().equals(target.id())) {
				requireCovers(actor, target);
			}
			String username = target.username().toLowerCase();
			if (username.length() >= 3 && password.toLowerCase().contains(username)) {
				throw passwordError("The password must not contain the username.");
			}
			replaceUser(target.withPassword(hash, Instant.now()));
			// A new password starts with a clean slate: earlier failures were against the old one.
			loginThrottle.reset(target.username());
			record(actor, "password_set", (target.passwordHash() == null ? "Set" : "Changed") + " password for " + target.fullName());
			return commit(before);
		}
	}

	/**
	 * Verifies a username and password for another RCM service's sign-in and returns the user's access.
	 * Failures throw {@link AuthenticationFailedException}; the password check runs before the active
	 * check so account status isn't revealed without the right password.
	 */
	public UserAccess authenticate(String username, String password) {
		String name = username == null ? "" : username.trim();
		loginThrottle.checkNotLocked(name);

		AppUser user;
		synchronized (this) {
			user = users.stream().filter(u -> u.username().equalsIgnoreCase(name)).findFirst().orElse(null);
		}
		String hash = user == null || user.passwordHash() == null ? DUMMY_HASH : user.passwordHash();
		boolean matches = password != null && passwordEncoder.matches(password, hash);

		// Checked after the dummy comparison above, so this path takes as long as a wrong password.
		// Not counted toward the lockout: nothing was guessed wrong here. A caller that falls back to its
		// own password store on no_password must throttle that path itself.
		if (user != null && user.passwordHash() == null) {
			throw new AuthenticationFailedException(AuthenticationFailedException.Reason.NO_PASSWORD);
		}
		if (user == null || !matches) {
			loginThrottle.recordFailure(name);
			throw new AuthenticationFailedException(AuthenticationFailedException.Reason.INVALID_CREDENTIALS);
		}
		loginThrottle.reset(name);
		if (!user.isActive()) {
			throw new AuthenticationFailedException(AuthenticationFailedException.Reason.INACTIVE);
		}
		return accessFor(user.username()).orElseThrow();
	}

	public synchronized AccessState deleteUser(String actorId, String id) {
		AppUser actor = requireActor(actorId, USERS_DELETE);
		StoredState before = snapshot();
		AppUser target = requireUser(id);
		if (target.id().equals(actor.id())) {
			throw ApiException.conflict("You cannot delete your own account.");
		}
		if (isLastActiveAdmin(target)) {
			throw ApiException.conflict("The last active Admin cannot be deleted.");
		}
		users.removeIf(u -> u.id().equals(id));
		record(actor, "user_deleted", "Deleted user " + target.fullName());
		return commit(before);
	}

	public synchronized AccessState toggleStatus(String actorId, String id) {
		AppUser actor = requireActor(actorId, USERS_EDIT);
		StoredState before = snapshot();
		AppUser target = requireUser(id);
		if (target.id().equals(actor.id())) {
			throw ApiException.conflict("You cannot deactivate your own account.");
		}
		if (isLastActiveAdmin(target)) {
			throw ApiException.conflict("The last active Admin cannot be deactivated.");
		}
		AppUser updated = target.withStatus(target.isActive() ? AppUser.INACTIVE : AppUser.ACTIVE);
		replaceUser(updated);
		record(actor, "status_changed", (updated.isActive() ? "Activated " : "Deactivated ") + updated.fullName());
		return commit(before);
	}

	/** Applies new permission sets per role ID. Locked roles are ignored; unknown permission IDs are rejected. */
	public synchronized AccessState updateRolePermissions(String actorId, Map<String, List<String>> changes) {
		AppUser actor = requireActor(actorId, ROLES_MANAGE);
		StoredState before = snapshot();
		changes.forEach((roleId, perms) -> {
			findRole(roleId).orElseThrow(() -> ApiException.badRequest("Unknown role: " + roleId));
			List<String> unknown = perms.stream().filter(p -> !PermissionCatalog.ALL_IDS.contains(p)).toList();
			if (!unknown.isEmpty()) {
				throw ApiException.badRequest("Unknown permissions: " + String.join(", ", unknown));
			}
		});

		List<Role> next = new ArrayList<>(roles.size());
		for (Role role : roles) {
			List<String> requested = changes.get(role.id());
			if (requested == null || role.locked()) {
				next.add(role);
				continue;
			}
			List<String> ordered = PermissionCatalog.ordered(requested);
			long granted = ordered.stream().filter(p -> !role.permissions().contains(p)).count();
			long revoked = role.permissions().stream().filter(p -> !ordered.contains(p)).count();
			if (granted == 0 && revoked == 0) {
				next.add(role);
				continue;
			}
			List<String> parts = new ArrayList<>();
			if (granted > 0) parts.add("+" + granted + " granted");
			if (revoked > 0) parts.add("−" + revoked + " revoked");
			record(actor, "permissions_updated", "Updated permissions for " + role.name() + " (" + String.join(", ", parts) + ")");
			next.add(role.withPermissions(ordered));
		}
		roles = next;
		return commit(before);
	}

	public synchronized AccessState reset(String actorId) {
		AppUser actor = requireActor(actorId, SYSTEM_CONFIGURE);
		StoredState before = snapshot();
		seed();
		record(actor, "data_reset", "Reset demo data to defaults");
		return commit(before);
	}

	// ---------------------------------------------------------------- helpers

	private AppUser requireActor(String actorId, String permission) {
		if (actorId == null || actorId.isBlank()) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "Missing X-User-Id header.");
		}
		AppUser actor = users.stream().filter(u -> u.id().equals(actorId)).findFirst()
				.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Unknown user."));
		if (!actor.isActive()) {
			throw ApiException.forbidden("Your account is inactive.");
		}
		requirePermission(actor, permission, null);
		return actor;
	}

	private void requirePermission(AppUser actor, String permission, String message) {
		boolean granted = findRole(actor.roleId()).map(r -> r.permissions().contains(permission)).orElse(false);
		if (!granted) {
			String label = PermissionCatalog.ALL.stream().filter(p -> p.id().equals(permission)).findFirst()
					.map(p -> p.label()).orElse(permission);
			throw ApiException.forbidden(message != null ? message : "Your role does not include the " + label + " permission.");
		}
	}

	/**
	 * Prevents privilege escalation through credentials: an actor may only set the password of a user
	 * whose permissions and clients are all within the actor's own.
	 */
	private void requireCovers(AppUser actor, AppUser target) {
		List<String> actorPerms = findRole(actor.roleId()).map(Role::permissions).orElse(List.of());
		List<String> targetPerms = findRole(target.roleId()).map(Role::permissions).orElse(List.of());
		boolean permsCovered = actorPerms.containsAll(targetPerms);
		boolean clientsCovered = actor.allClients()
				|| (!target.allClients() && actor.clientCodes().containsAll(target.clientCodes()));
		if (!permsCovered || !clientsCovered) {
			throw ApiException.forbidden("You can't set the password of a user who has access you don't have.");
		}
	}

	private static void checkPasswordShape(String password) {
		if (password == null || password.isEmpty()) {
			throw passwordError("Enter a password.");
		}
		if (password.codePointCount(0, password.length()) < PASSWORD_MIN_LENGTH) {
			throw passwordError("Use at least " + PASSWORD_MIN_LENGTH + " characters.");
		}
		if (password.getBytes(StandardCharsets.UTF_8).length > PASSWORD_MAX_BYTES) {
			throw passwordError("The password is too long (72 bytes at most).");
		}
		if (password.isBlank()) {
			throw passwordError("The password can't be only spaces.");
		}
	}

	private static ApiException passwordError(String message) {
		return new ApiException(HttpStatus.BAD_REQUEST, message, Map.of("password", message));
	}

	private AppUser requireUser(String id) {
		return users.stream().filter(u -> u.id().equals(id)).findFirst()
				.orElseThrow(() -> ApiException.notFound("User not found."));
	}

	private Optional<Role> findRole(String roleId) {
		return roles.stream().filter(r -> r.id().equals(roleId)).findFirst();
	}

	private String roleName(String roleId) {
		return findRole(roleId).map(Role::name).orElse("Unknown role");
	}

	private boolean isLastActiveAdmin(AppUser user) {
		List<AppUser> activeAdmins = users.stream()
				.filter(u -> SeedData.ADMIN_ROLE_ID.equals(u.roleId()) && u.isActive())
				.toList();
		return activeAdmins.size() == 1 && activeAdmins.getFirst().id().equals(user.id());
	}

	private void replaceUser(AppUser updated) {
		users.replaceAll(u -> u.id().equals(updated.id()) ? updated : u);
	}

	private void validate(UserRequest r, String editingId, ClientDirectory directory) {
		Map<String, String> errors = new LinkedHashMap<>();
		List<AppUser> others = users.stream().filter(u -> !u.id().equals(editingId)).toList();

		if (r.username().isEmpty()) errors.put("username", "Username is required.");
		else if (!USERNAME.matcher(r.username()).matches()) errors.put("username", "Use 3–32 lowercase letters, digits, dots, dashes or underscores.");
		else if (others.stream().anyMatch(u -> u.username().equalsIgnoreCase(r.username()))) errors.put("username", "This username is already taken.");

		validateName("firstName", "First name", r.firstName(), errors);
		validateName("lastName", "Last name", r.lastName(), errors);

		if (r.email().isEmpty()) errors.put("email", "Email is required.");
		else if (!EMAIL.matcher(r.email()).matches()) errors.put("email", "Enter a valid email address (e.g. name@organization.com).");
		else if (others.stream().anyMatch(u -> u.email().equalsIgnoreCase(r.email()))) errors.put("email", "A user with this email already exists.");

		if (r.employeeId().isEmpty()) errors.put("employeeId", "Employee ID is required.");
		else if (!EMPLOYEE_ID.matcher(r.employeeId()).matches()) errors.put("employeeId", "Use the format EMP-1234 (4–6 digits).");
		else if (others.stream().anyMatch(u -> u.employeeId().equalsIgnoreCase(r.employeeId()))) errors.put("employeeId", "This Employee ID is already assigned.");

		if (!SeedData.DEPARTMENTS.contains(r.department())) errors.put("department", "Select a department.");
		if (findRole(r.roleId()).isEmpty()) errors.put("roleId", "Select a role.");

		if (!r.grantsAllClients()) {
			if (r.clientCodes().isEmpty()) {
				errors.put("clientCodes", "Select at least one client, or grant access to all clients.");
			} else if (directory.available()) {
				// Unknown codes are only detectable while Charge is reachable; during an outage codes are accepted as-is.
				List<String> known = directory.clients().stream().map(ClientDirectory.Client::clientCode).toList();
				List<String> unknown = r.clientCodes().stream().filter(c -> !known.contains(c)).toList();
				if (!unknown.isEmpty()) errors.put("clientCodes", "Unknown client: " + String.join(", ", unknown) + ".");
			}
		}

		if (!errors.isEmpty()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Please correct the highlighted fields.", errors);
		}
	}

	private static void validateName(String field, String label, String value, Map<String, String> errors) {
		if (value.isEmpty()) errors.put(field, label + " is required.");
		else if (!NAME.matcher(value).matches()) errors.put(field, label + " contains invalid characters.");
		else if (value.length() > 50) errors.put(field, label + " must be 50 characters or fewer.");
	}

	private void record(AppUser actor, String type, String message) {
		activity.addFirst(new ActivityEntry(UUID.randomUUID().toString(), type, Instant.now(), actor.fullName(), message));
		while (activity.size() > MAX_ACTIVITY) {
			activity.removeLast();
		}
	}

	// ------------------------------------------------------------ persistence

	private void seed() {
		Instant now = Instant.now();
		users = new ArrayList<>(SeedData.users(now));
		roles = new ArrayList<>(SeedData.roles());
		activity = new ArrayList<>(SeedData.activity(now));
	}

	private void load() {
		if (Files.exists(dataFile)) {
			try {
				StoredState stored = json.readValue(dataFile.toFile(), StoredState.class);
				// Users saved before client access existed keep the access they had: all clients.
				users = new ArrayList<>(stored.users().stream()
						.map(u -> u.clientCodes() != null ? u
								: new AppUser(u.id(), u.username(), u.firstName(), u.lastName(), u.email(), u.employeeId(),
										u.department(), u.roleId(), u.status(), u.createdAt(), u.online(), true, List.of(), null, null))
						.toList());
				// Drop permissions no longer in the catalog; the locked Admin role always has everything.
				roles = new ArrayList<>(stored.roles().stream()
						.map(r -> r.withPermissions(r.locked() ? PermissionCatalog.ALL_IDS : PermissionCatalog.ordered(r.permissions())))
						.toList());
				activity = new ArrayList<>(stored.activity());
				log.info("Loaded access data from {} ({} users, {} roles)", dataFile.toAbsolutePath(), users.size(), roles.size());
				return;
			} catch (RuntimeException e) {
				// Never overwrite data we couldn't read: keep it beside the new file for recovery.
				Path backup = dataFile.resolveSibling(dataFile.getFileName() + ".unreadable-" + Instant.now().toEpochMilli());
				try {
					Files.move(dataFile, backup);
				} catch (IOException moveFailure) {
					throw new IllegalStateException("Cannot read " + dataFile.toAbsolutePath() + " and cannot back it up; refusing to overwrite it", e);
				}
				log.error("Could not read {}; moved it to {} and starting from seed data", dataFile.toAbsolutePath(), backup.getFileName(), e);
			}
		}
		seed();
		commit(null);
		log.info("Seeded access data to {}", dataFile.toAbsolutePath());
	}

	private StoredState snapshot() {
		return new StoredState(List.copyOf(users), List.copyOf(roles), List.copyOf(activity));
	}

	/**
	 * Writes state atomically (temp file + move) and returns the new snapshot. If the write fails,
	 * in-memory state is rolled back to {@code before} so memory and disk stay consistent.
	 */
	private AccessState commit(StoredState before) {
		try {
			Path dir = dataFile.toAbsolutePath().getParent();
			Files.createDirectories(dir);
			Path tmp = Files.createTempFile(dir, "access-", ".json.tmp");
			json.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), new StoredState(users, roles, activity));
			Files.move(tmp, dataFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException | RuntimeException e) {
			log.error("Failed to persist access data to {}", dataFile.toAbsolutePath(), e);
			if (before != null) {
				users = new ArrayList<>(before.users());
				roles = new ArrayList<>(before.roles());
				activity = new ArrayList<>(before.activity());
			}
			throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not save changes. Please try again.");
		}
		return state();
	}
}
