package com.rcm.common;

import java.time.Instant;

/**
 * One audit-log entry, as sent to audit-service. The ID is assigned by the producer, so redelivery
 * from an outbox never creates duplicates.
 *
 * @param type one of user_created, user_updated, user_deleted, status_changed, role_assigned,
 *             clients_changed, password_set, permissions_updated, data_reset
 */
public record AuditEvent(String id, String type, Instant timestamp, String actor, String message) {
}
