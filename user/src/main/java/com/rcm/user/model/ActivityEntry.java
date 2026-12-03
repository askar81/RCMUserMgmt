package com.rcm.user.model;

import java.time.Instant;

/**
 * Audit log entry.
 *
 * @param type one of user_created, user_updated, user_deleted, status_changed, role_assigned,
 *             permissions_updated, data_reset
 */
public record ActivityEntry(String id, String type, Instant timestamp, String actor, String message) {
}
