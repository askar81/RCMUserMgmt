package com.rcm.user.model;

import java.util.List;

/**
 * Clients as defined in RCM Charge, for assigning client access.
 *
 * @param available false when RCM Charge could not be reached; {@code clients} is then empty
 * @param message   reason the list is unavailable, for display
 */
public record ClientDirectory(boolean available, List<Client> clients, String message) {

	/** A client from RCM Charge's Client Dictionary. {@code clientCode} is immutable and is what users are granted. */
	public record Client(Long clientId, String clientCode, String name, boolean active) {
	}

	public static ClientDirectory unavailable(String message) {
		return new ClientDirectory(false, List.of(), message);
	}
}
