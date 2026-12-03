package com.rcm.access;

import java.util.List;

/** The default RCM role matrix, used on first start (without legacy data) and by "Reset demo data". */
final class RoleSeed {

	static final String ADMIN_ROLE_ID = "admin";

	private RoleSeed() {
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
}
