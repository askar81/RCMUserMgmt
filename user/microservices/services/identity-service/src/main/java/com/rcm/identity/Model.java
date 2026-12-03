package com.rcm.identity;

import java.time.Instant;
import java.util.List;

/** Records exchanged by identity-service. Field names match the React app and RCM Charge contracts. */
public final class Model {

	private Model() {
	}

	/**
	 * A user as stored, including the password hash. Never serialized to callers; see {@link UserView}.
	 *
	 * @param clientCodes RCM Charge client codes granted when {@code allClients} is false
	 */
	public record AppUser(
			String id,
			String username,
			String firstName,
			String lastName,
			String email,
			String employeeId,
			String department,
			String roleId,
			String status,
			Instant createdAt,
			boolean online,
			boolean allClients,
			List<String> clientCodes,
			String passwordHash,
			Instant passwordChangedAt) {

		public static final String ACTIVE = "Active";
		public static final String INACTIVE = "Inactive";

		public boolean isActive() {
			return ACTIVE.equals(status);
		}

		public String fullName() {
			return firstName + " " + lastName;
		}

		/** Client scope for the audit log, e.g. "all clients" or "DEMO, DEMO2". */
		public String clientScope() {
			if (allClients) return "all clients";
			return clientCodes.isEmpty() ? "no clients" : String.join(", ", clientCodes);
		}

		public boolean sameClientScope(AppUser other) {
			return allClients == other.allClients && clientCodes.equals(other.clientCodes);
		}
	}

	/** A user as returned by the admin API: no hash, only whether a password is set. */
	public record UserView(
			String id,
			String username,
			String firstName,
			String lastName,
			String email,
			String employeeId,
			String department,
			String roleId,
			String status,
			Instant createdAt,
			boolean online,
			boolean allClients,
			List<String> clientCodes,
			boolean hasPassword,
			Instant passwordChangedAt) {

		static UserView of(AppUser u) {
			return new UserView(u.id(), u.username(), u.firstName(), u.lastName(), u.email(), u.employeeId(),
					u.department(), u.roleId(), u.status(), u.createdAt(), u.online(), u.allClients(), u.clientCodes(),
					u.passwordHash() != null, u.passwordChangedAt());
		}
	}

	/**
	 * Body for creating or updating a user.
	 *
	 * @param allClients true grants every client; absent means false
	 */
	public record UserRequest(
			String username,
			String firstName,
			String lastName,
			String email,
			String employeeId,
			String department,
			String roleId,
			Boolean allClients,
			List<String> clientCodes) {

		public boolean grantsAllClients() {
			return Boolean.TRUE.equals(allClients);
		}

		public UserRequest normalized() {
			boolean all = grantsAllClients();
			List<String> codes = all || clientCodes == null ? List.of()
					: clientCodes.stream().map(Model::trim).filter(c -> !c.isEmpty()).map(String::toUpperCase)
							.distinct().sorted().toList();
			return new UserRequest(trim(username).toLowerCase(), trim(firstName), trim(lastName),
					trim(email).toLowerCase(), trim(employeeId).toUpperCase(), trim(department), trim(roleId), all, codes);
		}
	}

	/** Body for {@code PUT /api/users/{id}/password}. */
	public record PasswordRequest(String password) {
		@Override
		public String toString() {
			return "PasswordRequest[password=****]";
		}
	}

	/** Body for {@code POST /api/access/authenticate}. */
	public record AuthenticateRequest(String username, String password) {
		@Override
		public String toString() {
			return "AuthenticateRequest[username=" + username + ", password=****]";
		}
	}

	/**
	 * Effective access for other RCM services. Inactive users have no permissions and no clients.
	 *
	 * @param clients client codes when {@code allClients} is false; empty means none
	 */
	public record UserAccess(String username, boolean active, String roleId, String roleName, List<String> permissions,
			boolean allClients, List<String> clients) {
	}

	/** The acting user, resolved by the gateway from the UI's {@code X-User-Id}. */
	public record ActorView(String id, String name, boolean active, String roleId, List<String> permissions,
			boolean allClients, List<String> clients) {
	}

	/** A role as read from access-service. */
	public record RoleView(String id, String name, List<String> permissions, boolean locked) {
	}

	/** Clients from RCM Charge; {@code available} is false when Charge can't be reached. */
	public record ClientDirectory(boolean available, List<Client> clients, String message) {

		public record Client(Long clientId, String clientCode, String name, boolean active) {
		}

		static ClientDirectory unavailable(String message) {
			return new ClientDirectory(false, List.of(), message);
		}
	}

	private static String trim(String s) {
		return s == null ? "" : s.trim();
	}
}
