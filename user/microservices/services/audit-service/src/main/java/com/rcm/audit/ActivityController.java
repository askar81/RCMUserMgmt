package com.rcm.audit;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.rcm.common.AuditEvent;

@RestController
class ActivityController {

	private static final int MAX_LIMIT = 500;

	private final ActivityRepository activity;

	ActivityController(ActivityRepository activity) {
		this.activity = activity;
	}

	/** Newest first. The log itself is kept in full; this only limits how much is returned. */
	@GetMapping("/api/activity")
	List<AuditEvent> latest(@RequestParam(defaultValue = "200") int limit) {
		return activity.latest(Math.clamp(limit, 1, MAX_LIMIT));
	}

	/** Called by the other services' outbox relays. Idempotent per event ID. */
	@PostMapping("/internal/events")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void receive(@RequestBody List<AuditEvent> events) {
		activity.insertNew(events);
	}

	/** "Reset demo data": replaces the log with the demo history. identity-service checks permission. */
	@PostMapping("/internal/reset")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Transactional
	public void reset() {
		activity.deleteAll();
		activity.insertNew(seed(Instant.now()));
	}

	static List<AuditEvent> seed(Instant now) {
		String actor = "Priya Raman";
		return List.of(
				new AuditEvent("seed-6", "user_created", now.minus(Duration.ofMinutes(42)), actor, "Created user Kwame Asante as Denial / AR Specialist"),
				new AuditEvent("seed-5", "status_changed", now.minus(Duration.ofHours(3)), actor, "Deactivated Sofia Martinez"),
				new AuditEvent("seed-4", "permissions_updated", now.minus(Duration.ofDays(1)), actor, "Updated permissions for Billing / Claims (+1 granted)"),
				new AuditEvent("seed-3", "role_assigned", now.minus(Duration.ofDays(2)), actor, "Assigned Medical Coder role to James O'Brien"),
				new AuditEvent("seed-2", "user_created", now.minus(Duration.ofDays(5)), actor, "Created user Mei Tanaka as Billing / Claims"),
				new AuditEvent("seed-1", "permissions_updated", now.minus(Duration.ofDays(9)), actor, "Updated permissions for Financial Analyst (+1 granted, −1 revoked)"));
	}
}
