package com.rcm.common;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Transactional outbox for audit events. {@link #record} writes the event into the producing service's
 * own {@code outbox_event} table inside the caller's transaction, so a change and its audit entry are
 * saved together or not at all. {@link #relay} delivers pending events to audit-service; it retries
 * until audit-service accepts them, and audit-service ignores events it has already stored.
 *
 * <p>Each producing service needs this table (see its Flyway migrations):
 * {@code outbox_event(id varchar primary key, type, occurred_at, actor, message, sent_at)}.
 */
public class AuditOutbox {

	private static final Logger log = LoggerFactory.getLogger(AuditOutbox.class);
	private static final int BATCH = 100;

	private final JdbcClient jdbc;
	private final RestClient audit;

	public AuditOutbox(JdbcClient jdbc, RestClient audit) {
		this.jdbc = jdbc;
		this.audit = audit;
	}

	/** Queues an event. Call inside the same transaction as the change it describes. */
	public void record(String actor, String type, String message) {
		jdbc.sql("insert into outbox_event (id, type, occurred_at, actor, message) values (?, ?, ?, ?, ?)")
				.params(UUID.randomUUID().toString(), type, Timestamp.from(Instant.now()), actor, message)
				.update();
	}

	@Scheduled(fixedDelayString = "${rcm.audit.relay-interval:2000}")
	public void relay() {
		List<AuditEvent> pending = jdbc.sql("""
				select id, type, occurred_at, actor, message from outbox_event
				where sent_at is null order by occurred_at, id limit ?""")
				.param(BATCH)
				.query((rs, i) -> new AuditEvent(rs.getString("id"), rs.getString("type"),
						rs.getTimestamp("occurred_at").toInstant(), rs.getString("actor"), rs.getString("message")))
				.list();
		if (pending.isEmpty()) {
			return;
		}
		try {
			audit.post().uri("/internal/events").body(pending).retrieve().toBodilessEntity();
		} catch (RestClientException e) {
			log.warn("audit-service unavailable; {} event(s) will be retried: {}", pending.size(), e.getMessage());
			return;
		}
		Timestamp now = Timestamp.from(Instant.now());
		for (AuditEvent event : pending) {
			jdbc.sql("update outbox_event set sent_at = ? where id = ?").params(now, event.id()).update();
		}
		// Keep a day of delivered events for troubleshooting, then drop them.
		jdbc.sql("delete from outbox_event where sent_at < ?")
				.param(Timestamp.from(Instant.now().minusSeconds(86_400)))
				.update();
	}
}
