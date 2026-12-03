package com.rcm.audit;

import java.sql.Timestamp;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.rcm.common.AuditEvent;

@Repository
class ActivityRepository {

	private final JdbcClient jdbc;

	ActivityRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	List<AuditEvent> latest(int limit) {
		return jdbc.sql("select id, type, occurred_at, actor, message from activity order by occurred_at desc, id desc limit ?")
				.param(limit)
				.query((rs, i) -> new AuditEvent(rs.getString("id"), rs.getString("type"),
						rs.getTimestamp("occurred_at").toInstant(), rs.getString("actor"), rs.getString("message")))
				.list();
	}

	/** Stores events, silently skipping IDs already stored (outbox redelivery). Returns how many were new. */
	int insertNew(List<AuditEvent> events) {
		int inserted = 0;
		for (AuditEvent e : events) {
			inserted += jdbc.sql("""
					insert into activity (id, type, occurred_at, actor, message) values (?, ?, ?, ?, ?)
					on conflict (id) do nothing""")
					.params(e.id(), e.type(), Timestamp.from(e.timestamp()), e.actor(), e.message())
					.update();
		}
		return inserted;
	}

	boolean isEmpty() {
		return jdbc.sql("select count(*) from activity").query(Long.class).single() == 0;
	}

	void deleteAll() {
		jdbc.sql("delete from activity").update();
	}
}
