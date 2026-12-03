package com.rcm.user.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.rcm.user.model.ActivityEntry;
import com.rcm.user.model.AppUser;
import com.rcm.user.model.Role;

/** Initial demo data: the RCM role matrix, ten users and a short activity history. */
final class SeedData {

	static final String ADMIN_ROLE_ID = "admin";

	static final List<String> DEPARTMENTS = List.of(
			"Administration",
			"Patient Access",
			"Health Information Management",
			"Billing Office",
			"Accounts Receivable",
			"Finance");

	private SeedData() {
	}

	static List<Role> roles() {
		return List.of(
				new Role(ADMIN_ROLE_ID, "Admin User",
						"Full system access, user provisioning and global configuration.", "blue",
						PermissionCatalog.ALL_IDS, List.of(), true),
				new Role("registration", "Patient Registration",
						"Front desk / intake: demographics, eligibility, intake documents and encounter creation.", "orange",
						List.of("patient.view", "patient.edit", "eligibility.verify", "documents.upload",
								"encounter.view", "encounter.edit"),
						List.of("Coding", "Billing & claims", "System configuration"), false),
				new Role("coder", "Medical Coder",
						"Reviews charts, assigns ICD-10, CPT and HCPCS codes and releases HL7 encounters from QA.", "aqua",
						List.of("patient.view", "encounter.view", "encounter.qa.release", "hl7.view", "dictionary.view",
								"charts.view", "clinical.review", "coding.assign"),
						List.of("Changing patient demographics", "Submitting claims to clearinghouses"), false),
				new Role("biller", "Billing / Claims",
						"Generates and submits CMS-1500 / UB-04 claims, manages scrubber rules.", "yellow",
						List.of("patient.view", "encounter.view", "dictionary.view", "charts.view",
								"claims.generate", "claims.submit", "claims.rules"),
						List.of("Modifying medical codes"), false),
				new Role("ar", "Denial / AR Specialist",
						"Works denials, appeals, adjustments and follow-up queues.", "magenta",
						List.of("patient.view", "encounter.view", "denials.view", "appeals.log", "adjustments.post",
								"ar.followup"),
						List.of("Modifying medical codes", "System configuration"), false),
				new Role("finance", "Financial Analyst",
						"Account manager: financial reporting, KPIs and exports. Read-only patient access.", "green",
						List.of("patient.view", "encounter.view", "charts.view", "reports.view", "kpi.view",
								"reports.export"),
						List.of("Editing patient files", "Coding", "Claim submission"), false))
				.stream()
				.map(r -> r.withPermissions(PermissionCatalog.ordered(r.permissions())))
				.toList();
	}

	static final String SEED_ADMIN_ID = "u-1001";

	static List<AppUser> users(Instant now) {
		// Client codes match the demo clients in RCM Charge's Client Dictionary (DEMO, DEMO2).
		List<String> all = null;
		return List.of(
				user(SEED_ADMIN_ID, "admin", "Priya", "Raman", "Administration", "admin", true, true, now.minus(days(420)), all),
				user("u-1002", "mjohnson", "Marcus", "Johnson", "Patient Access", "registration", true, true, now.minus(days(310)), List.of("DEMO")),
				user("u-1003", "erodriguez", "Elena", "Rodriguez", "Health Information Management", "coder", true, true, now.minus(days(275)), all),
				user("u-1004", "dchen", "David", "Chen", "Billing Office", "biller", true, false, now.minus(days(198)), List.of("DEMO", "DEMO2")),
				user("u-1005", "aokafor", "Aisha", "Okafor", "Accounts Receivable", "ar", true, true, now.minus(days(150)), List.of("DEMO")),
				user("u-1006", "rwhitfield", "Robert", "Whitfield", "Finance", "finance", true, false, now.minus(days(122)), all),
				user("u-1007", "smartinez", "Sofia", "Martinez", "Patient Access", "registration", false, false, now.minus(days(96)), List.of("DEMO2")),
				user("u-1008", "jobrien", "James", "O'Brien", "Health Information Management", "coder", true, true, now.minus(days(2)), List.of("DEMO2")),
				user("u-1009", "mtanaka", "Mei", "Tanaka", "Billing Office", "biller", true, false, now.minus(days(5)), List.of("DEMO")),
				user("u-1010", "kasante", "Kwame", "Asante", "Accounts Receivable", "ar", true, false, now.minus(Duration.ofMinutes(42)), List.of("DEMO2")));
	}

	static List<ActivityEntry> activity(Instant now) {
		String actor = "Priya Raman";
		return List.of(
				new ActivityEntry("a-6", "user_created", now.minus(Duration.ofMinutes(42)), actor, "Created user Kwame Asante as Denial / AR Specialist"),
				new ActivityEntry("a-5", "status_changed", now.minus(Duration.ofHours(3)), actor, "Deactivated Sofia Martinez"),
				new ActivityEntry("a-4", "permissions_updated", now.minus(days(1)), actor, "Updated permissions for Billing / Claims (+1 granted)"),
				new ActivityEntry("a-3", "role_assigned", now.minus(days(2)), actor, "Assigned Medical Coder role to James O'Brien"),
				new ActivityEntry("a-2", "user_created", now.minus(days(5)), actor, "Created user Mei Tanaka as Billing / Claims"),
				new ActivityEntry("a-1", "permissions_updated", now.minus(days(9)), actor, "Updated permissions for Financial Analyst (+1 granted, −1 revoked)"));
	}

	private static Duration days(long d) {
		return Duration.ofDays(d);
	}

	/** {@code clientCodes} of null grants all clients. */
	private static AppUser user(String id, String username, String first, String last, String dept, String roleId,
			boolean active, boolean online, Instant createdAt, List<String> clientCodes) {
		String email = (first + "." + last).toLowerCase().replace("'", "") + "@rcmhealth.com";
		String employeeId = "EMP-" + id.substring(2);
		return new AppUser(id, username, first, last, email, employeeId, dept, roleId,
				active ? AppUser.ACTIVE : AppUser.INACTIVE, createdAt, active && online,
				clientCodes == null, clientCodes == null ? List.of() : clientCodes, null, null);
	}
}
