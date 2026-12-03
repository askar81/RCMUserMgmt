package com.rcm.identity;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.rcm.common.Actor;
import com.rcm.common.ApiException;
import com.rcm.common.AuditOutbox;
import com.rcm.identity.AuthenticationFailedException.Reason;
import com.rcm.identity.Model.ActorView;
import com.rcm.identity.Model.AppUser;
import com.rcm.identity.Model.ClientDirectory;
import com.rcm.identity.Model.PasswordRequest;
import com.rcm.identity.Model.RoleView;
import com.rcm.identity.Model.UserAccess;
import com.rcm.identity.Model.UserRequest;
import com.rcm.identity.Model.UserView;
import com.rcm.identity.PlatformClients.AccessServiceClient;
import com.rcm.identity.PlatformClients.AuditServiceClient;
import com.rcm.identity.PlatformClients.ChargeClients;

/**
 * Users, passwords and sign-in. Remote reads (roles from access-service, clients from RCM Charge) happen
 * before each database transaction starts, so no connection is held across a network call.
 */
@Service
public class UserService {

	static final String USERS_CREATE = "users.create";
	static final String USERS_EDIT = "users.edit";
	static final String USERS_DELETE = "users.delete";
	static final String ROLES_MANAGE = "roles.manage";
	static final String SYSTEM_CONFIGURE = "system.configure";

	static final List<String> DEPARTMENTS = List.of("Administration", "Patient Access", "Health Information Management",
			"Billing Office", "Accounts Receivable", "Finance");

	private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
	private static final Pattern EMPLOYEE_ID = Pattern.compile("^EMP-\\d{4,6}$");
	private static final Pattern USERNAME = Pattern.compile("^[a-z0-9._-]{3,32}$");
	private static final Pattern NAME = Pattern.compile("^\\p{L}[\\p{L}'’ .-]*$");

	/** BCrypt only uses the first 72 bytes of input, so longer passwords would be silently truncated. */
	private static final int PASSWORD_MAX_BYTES = 72;
	private static final int PASSWORD_MIN_LENGTH = 12;

	/**
	 * {@code {bcrypt}$2a$12$...}: Spring Security's standard format, so the algorithm can be upgraded later
	 * without invalidating existing passwords.
	 */
	private static final PasswordEncoder PASSWORDS = new DelegatingPasswordEncoder("bcrypt",
			Map.of("bcrypt", new BCryptPasswordEncoder(12)));

	/** Compared against when a user has no hash, so failures take the same time whether or not the user exists. */
	private static final String DUMMY_HASH = PASSWORDS.encode("timing-equalizer");

	private final UserRepository users;
	private final LoginThrottle throttle;
	private final AccessServiceClient access;
	private final AuditServiceClient auditService;
	private final ChargeClients charge;
	private final AuditOutbox audit;
	private final TransactionTemplate tx;
	private final Clock clock;

	UserService(UserRepository users, LoginThrottle throttle, AccessServiceClient access, AuditServiceClient auditService,
			ChargeClients charge, AuditOutbox audit, TransactionTemplate tx, Clock clock) {
		this.users = users;
		this.throttle = throttle;
		this.access = access;
		this.auditService = auditService;
		this.charge = charge;
		this.audit = audit;
		this.tx = tx;
		this.clock = clock;
	}

	// ------------------------------------------------------------------ reads

	public List<UserView> list() {
		return users.findAll().stream().map(UserView::of).toList();
	}

	public ClientDirectory clients() {
		return charge.directory();
	}

	/** The acting user for the gateway. Inactive users resolve with no permissions. */
	public Optional<ActorView> actor(String id) {
		return users.findById(id).map(u -> {
			Optional<RoleView> role = role(access.roles(), u.roleId());
			boolean active = u.isActive();
			return new ActorView(u.id(), u.fullName(), active, u.roleId(),
					active ? role.map(RoleView::permissions).orElse(List.of()) : List.of(),
					active && u.allClients(), active && !u.allClients() ? u.clientCodes() : List.of());
		});
	}

	/** Effective access for other RCM services. Inactive users get no permissions and no clients. */
	public Optional<UserAccess> accessFor(String username) {
		return users.findByUsername(username).map(u -> toAccess(u, access.roles()));
	}

	// ---------------------------------------------------------------- sign-in

	/**
	 * Verifies a sign-in for another RCM service. The password is checked before account status, so status
	 * isn't revealed without the right password. Unknown users cost the same BCrypt work as real ones.
	 */
	public UserAccess authenticate(String username, String password) {
		String name = username == null ? "" : username.trim();
		throttle.checkNotLocked(name);

		AppUser user = name.isEmpty() ? null : users.findByUsername(name).orElse(null);
		String hash = user == null || user.passwordHash() == null ? DUMMY_HASH : user.passwordHash();
		boolean matches = password != null && PASSWORDS.matches(password, hash);

		// Not counted toward the lockout: nothing was guessed wrong. A caller that falls back to its own
		// password store on no_password must throttle that path itself.
		if (user != null && user.passwordHash() == null) {
			throw new AuthenticationFailedException(Reason.NO_PASSWORD);
		}
		if (user == null || !matches) {
			throttle.recordFailure(name);
			throw new AuthenticationFailedException(Reason.INVALID_CREDENTIALS);
		}
		throttle.reset(name);
		if (!user.isActive()) {
			throw new AuthenticationFailedException(Reason.INACTIVE);
		}
		return toAccess(user, access.roles());
	}

	// -------------------------------------------------------------- mutations

	public UserView create(Actor actor, UserRequest request) {
		actor.require(USERS_CREATE, "Create Users");
		List<RoleView> roles = access.roles();
		ClientDirectory directory = charge.directory();
		return inTx(() -> {
			users.lockForUpdate();
			UserRequest r = request.normalized();
			validate(r, null, roles, directory);
			AppUser user = new AppUser("u-" + UUID.randomUUID().toString().substring(0, 8), r.username(), r.firstName(),
					r.lastName(), r.email(), r.employeeId(), r.department(), r.roleId(), AppUser.ACTIVE, clock.instant(),
					false, r.grantsAllClients(), r.clientCodes(), null, null);
			users.insert(user);
			audit.record(actor.name(), "user_created", "Created user " + user.fullName() + " as "
					+ roleName(roles, user.roleId()) + " with access to " + user.clientScope());
			return UserView.of(user);
		});
	}

	public UserView update(Actor actor, String id, UserRequest request) {
		actor.require(USERS_EDIT, "Edit Users");
		List<RoleView> roles = access.roles();
		ClientDirectory directory = charge.directory();
		return inTx(() -> {
			users.lockForUpdate();
			AppUser existing = requireUser(id);
			UserRequest r = request.normalized();
			validate(r, id, roles, directory);
			AppUser updated = new AppUser(id, r.username(), r.firstName(), r.lastName(), r.email(), r.employeeId(),
					r.department(), r.roleId(), existing.status(), existing.createdAt(), existing.online(),
					r.grantsAllClients(), r.clientCodes(), existing.passwordHash(), existing.passwordChangedAt());

			boolean roleChanged = !existing.roleId().equals(updated.roleId());
			boolean clientsChanged = !existing.sameClientScope(updated);
			if (roleChanged) {
				requirePermission(actor, ROLES_MANAGE, "Changing a user's role requires the Assign Roles & Permissions permission.");
				if (!isLocked(roles, updated.roleId()) && isLastActiveAdmin(existing, roles)) {
					throw ApiException.conflict("At least one active Admin is required. Assign another Admin first.");
				}
			}
			if (clientsChanged) {
				requirePermission(actor, ROLES_MANAGE, "Changing client access requires the Assign Roles & Permissions permission.");
			}
			users.updateProfile(updated);
			if (roleChanged) {
				audit.record(actor.name(), "role_assigned", "Changed " + updated.fullName() + "'s role from "
						+ roleName(roles, existing.roleId()) + " to " + roleName(roles, updated.roleId()));
			}
			if (clientsChanged) {
				audit.record(actor.name(), "clients_changed", "Changed " + updated.fullName() + "'s client access from "
						+ existing.clientScope() + " to " + updated.clientScope());
			}
			if (!roleChanged && !clientsChanged) {
				audit.record(actor.name(), "user_updated", "Updated profile for " + updated.fullName());
			}
			return UserView.of(updated);
		});
	}

	public void delete(Actor actor, String id) {
		actor.require(USERS_DELETE, "Delete Users");
		List<RoleView> roles = access.roles();
		inTx(() -> {
			users.lockForUpdate();
			AppUser target = requireUser(id);
			if (target.id().equals(actor.id())) {
				throw ApiException.conflict("You cannot delete your own account.");
			}
			if (isLastActiveAdmin(target, roles)) {
				throw ApiException.conflict("The last active Admin cannot be deleted.");
			}
			users.delete(id);
			audit.record(actor.name(), "user_deleted", "Deleted user " + target.fullName());
			return null;
		});
	}

	public UserView toggleStatus(Actor actor, String id) {
		actor.require(USERS_EDIT, "Edit Users");
		List<RoleView> roles = access.roles();
		return inTx(() -> {
			users.lockForUpdate();
			AppUser target = requireUser(id);
			if (target.id().equals(actor.id())) {
				throw ApiException.conflict("You cannot deactivate your own account.");
			}
			if (isLastActiveAdmin(target, roles)) {
				throw ApiException.conflict("The last active Admin cannot be deactivated.");
			}
			String status = target.isActive() ? AppUser.INACTIVE : AppUser.ACTIVE;
			users.updateStatus(id, status);
			audit.record(actor.name(), "status_changed", (AppUser.ACTIVE.equals(status) ? "Activated " : "Deactivated ") + target.fullName());
			return UserView.of(users.findById(id).orElseThrow());
		});
	}

	/**
	 * Sets or replaces a password; only the BCrypt hash is stored. You can't set the password of someone
	 * with permissions or clients you don't have (that would let you sign in as them).
	 */
	public UserView setPassword(Actor actor, String id, PasswordRequest request) {
		actor.require(USERS_EDIT, "Edit Users");
		String password = request == null ? null : request.password();
		checkPasswordShape(password);
		String hash = PASSWORDS.encode(password);
		List<RoleView> roles = access.roles();
		return inTx(() -> {
			AppUser target = requireUser(id);
			if (!actor.id().equals(target.id())) {
				requireCovers(actor, target, roles);
			}
			String username = target.username().toLowerCase();
			if (username.length() >= 3 && password.toLowerCase().contains(username)) {
				throw passwordError("The password must not contain the username.");
			}
			users.updatePassword(id, hash, clock.instant());
			// A new password starts with a clean slate: earlier failures were against the old one.
			throttle.reset(target.username());
			audit.record(actor.name(), "password_set",
					(target.passwordHash() == null ? "Set" : "Changed") + " password for " + target.fullName());
			return UserView.of(users.findById(id).orElseThrow());
		});
	}

	/**
	 * "Reset demo data" across the platform: roles (access-service), activity (audit-service), then users.
	 * Each service resets in its own transaction, so a failure part-way leaves earlier services reset.
	 */
	public void reset(Actor actor) {
		actor.require(SYSTEM_CONFIGURE, "Modify System Rules");
		access.reset();
		auditService.reset();
		inTx(() -> {
			users.lockForUpdate();
			users.deleteAll();
			SeedUsers.users(clock.instant()).forEach(users::insert);
			throttle.resetAll();
			audit.record(actor.name(), "data_reset", "Reset demo data to defaults");
			return null;
		});
	}

	// ---------------------------------------------------------------- helpers

	private <T> T inTx(Supplier<T> work) {
		return tx.execute(status -> work.get());
	}

	private UserAccess toAccess(AppUser u, List<RoleView> roles) {
		Optional<RoleView> role = role(roles, u.roleId());
		boolean active = u.isActive();
		return new UserAccess(u.username(), active, u.roleId(), role.map(RoleView::name).orElse(null),
				active ? role.map(RoleView::permissions).orElse(List.of()) : List.of(),
				active && u.allClients(), active && !u.allClients() ? u.clientCodes() : List.of());
	}

	private AppUser requireUser(String id) {
		return users.findById(id).orElseThrow(() -> ApiException.notFound("User not found."));
	}

	private static Optional<RoleView> role(List<RoleView> roles, String roleId) {
		return roles.stream().filter(r -> r.id().equals(roleId)).findFirst();
	}

	private static String roleName(List<RoleView> roles, String roleId) {
		return role(roles, roleId).map(RoleView::name).orElse("Unknown role");
	}

	private static boolean isLocked(List<RoleView> roles, String roleId) {
		return role(roles, roleId).map(RoleView::locked).orElse(false);
	}

	private boolean isLastActiveAdmin(AppUser user, List<RoleView> roles) {
		List<AppUser> activeAdmins = users.findAll().stream()
				.filter(u -> u.isActive() && isLocked(roles, u.roleId()))
				.toList();
		return activeAdmins.size() == 1 && activeAdmins.getFirst().id().equals(user.id());
	}

	private static void requirePermission(Actor actor, String permission, String message) {
		if (!actor.can(permission)) {
			throw ApiException.forbidden(message);
		}
	}

	private static void requireCovers(Actor actor, AppUser target, List<RoleView> roles) {
		Set<String> targetPerms = role(roles, target.roleId()).map(r -> Set.copyOf(r.permissions())).orElse(Set.of());
		boolean permsCovered = actor.permissions().containsAll(targetPerms);
		boolean clientsCovered = actor.allClients()
				|| (!target.allClients() && actor.clients().containsAll(target.clientCodes()));
		if (!permsCovered || !clientsCovered) {
			throw ApiException.forbidden("You can't set the password of a user who has access you don't have.");
		}
	}

	private void validate(UserRequest r, String editingId, List<RoleView> roles, ClientDirectory directory) {
		Map<String, String> errors = new LinkedHashMap<>();
		List<AppUser> others = users.findAll().stream().filter(u -> !u.id().equals(editingId)).toList();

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

		if (!DEPARTMENTS.contains(r.department())) errors.put("department", "Select a department.");
		if (role(roles, r.roleId()).isEmpty()) errors.put("roleId", "Select a role.");

		if (!r.grantsAllClients()) {
			if (r.clientCodes().isEmpty()) {
				errors.put("clientCodes", "Select at least one client, or grant access to all clients.");
			} else if (directory.available()) {
				// Unknown codes are only detectable while Charge is reachable; during an outage codes are accepted.
				Set<String> known = directory.clients().stream().map(ClientDirectory.Client::clientCode).collect(Collectors.toSet());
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

	private static void checkPasswordShape(String password) {
		if (password == null || password.isEmpty()) throw passwordError("Enter a password.");
		if (password.codePointCount(0, password.length()) < PASSWORD_MIN_LENGTH) throw passwordError("Use at least " + PASSWORD_MIN_LENGTH + " characters.");
		if (password.getBytes(StandardCharsets.UTF_8).length > PASSWORD_MAX_BYTES) throw passwordError("The password is too long (72 bytes at most).");
		if (password.isBlank()) throw passwordError("The password can't be only spaces.");
	}

	private static ApiException passwordError(String message) {
		return new ApiException(HttpStatus.BAD_REQUEST, message, Map.of("password", message));
	}
}
