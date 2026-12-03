package com.rcm.user.model;

import java.util.List;

/**
 * Body for creating or updating a user. Values are normalized by {@link #normalized()}.
 *
 * @param allClients  true grants every client; {@code clientCodes} is then ignored. Absent means false.
 * @param clientCodes RCM Charge client codes granted when {@code allClients} is false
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

	/** True only when explicitly requested. */
	public boolean grantsAllClients() {
		return Boolean.TRUE.equals(allClients);
	}

	public UserRequest normalized() {
		boolean all = grantsAllClients();
		List<String> codes = all || clientCodes == null ? List.of()
				: clientCodes.stream().map(UserRequest::trim).filter(c -> !c.isEmpty()).map(String::toUpperCase)
						.distinct().sorted().toList();
		return new UserRequest(
				trim(username).toLowerCase(),
				trim(firstName),
				trim(lastName),
				trim(email).toLowerCase(),
				trim(employeeId).toUpperCase(),
				trim(department),
				trim(roleId),
				all,
				codes);
	}

	private static String trim(String s) {
		return s == null ? "" : s.trim();
	}
}
