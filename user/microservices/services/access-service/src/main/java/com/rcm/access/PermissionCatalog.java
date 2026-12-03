package com.rcm.access;

import java.util.Collection;
import java.util.List;

import com.rcm.access.Role.Permission;


/** The fixed catalog of grantable permissions. Roles may only reference IDs listed here. */
public final class PermissionCatalog {

	public static final String USERS_VIEW = "users.view";
	public static final String USERS_CREATE = "users.create";
	public static final String USERS_EDIT = "users.edit";
	public static final String USERS_DELETE = "users.delete";
	public static final String ROLES_MANAGE = "roles.manage";
	public static final String SYSTEM_CONFIGURE = "system.configure";

	private static final String ADMIN = "System Administration";
	private static final String PATIENT = "Patient Access";
	private static final String CHARGE = "Charge Capture";
	private static final String CODING = "Clinical Coding";
	private static final String BILLING = "Billing & Claims";
	private static final String AR = "Denials & AR";
	private static final String FINANCE = "Finance & Reporting";

	public static final List<String> CATEGORIES = List.of(ADMIN, PATIENT, CHARGE, CODING, BILLING, AR, FINANCE);

	public static final List<Permission> ALL = List.of(
			new Permission(USERS_VIEW, "View User Directory", "Browse and search all user accounts.", ADMIN),
			new Permission(USERS_CREATE, "Create Users", "Provision new user accounts.", ADMIN),
			new Permission(USERS_EDIT, "Edit Users", "Update profiles, activate or deactivate accounts.", ADMIN),
			new Permission(USERS_DELETE, "Delete Users", "Permanently remove user accounts.", ADMIN),
			new Permission(ROLES_MANAGE, "Assign Roles & Permissions", "Assign roles and edit the permission matrix.", ADMIN),
			new Permission(SYSTEM_CONFIGURE, "Modify System Rules", "Change global system configuration and rules.", ADMIN),

			new Permission("patient.view", "View Patient Demographics", "Read-only access to patient files and demographics.", PATIENT),
			new Permission("patient.edit", "Create / Update Patient Demographics", "Register patients and edit demographic data.", PATIENT),
			new Permission("eligibility.verify", "Verify Insurance Eligibility", "Run real-time 270/271 eligibility checks.", PATIENT),
			new Permission("documents.upload", "Upload Intake Documents", "Attach insurance cards, IDs and consent forms.", PATIENT),

			new Permission("encounter.view", "View Encounters", "Browse encounters in Encounter Management.", CHARGE),
			new Permission("encounter.edit", "Create / Edit Encounters", "Create encounters and edit charge details.", CHARGE),
			new Permission("encounter.qa.release", "Release HL7 Encounters (QA)", "Review and release HL7-sourced encounters from QA.", CHARGE),
			new Permission("hl7.view", "View HL7 Staging", "Inspect inbound HL7 messages in the staging area.", CHARGE),
			new Permission("dictionary.view", "View Dictionaries", "View clients, providers, code library and code sets.", CHARGE),
			new Permission("dictionary.edit", "Edit Dictionaries", "Maintain clients, providers, code library and code sets.", CHARGE),

			new Permission("charts.view", "View Medical Records", "Access patient charts and encounter notes.", CODING),
			new Permission("clinical.review", "Review Clinical Documentation", "Review provider documentation for coding accuracy.", CODING),
			new Permission("coding.assign", "Assign ICD-10 / CPT / HCPCS Codes", "Assign and modify diagnosis and procedure codes.", CODING),

			new Permission("claims.generate", "Generate Claims (CMS-1500 / UB-04)", "Create professional and institutional claims.", BILLING),
			new Permission("claims.submit", "Submit Claims to Clearinghouse", "Transmit electronic and paper claims to payers.", BILLING),
			new Permission("claims.rules", "Manage Claim Validation Rules", "Configure claim scrubber edits and validation rules.", BILLING),

			new Permission("denials.view", "Access Denied Claims", "View denied and rejected claims with CARC/RARC codes.", AR),
			new Permission("appeals.log", "Log Appeals", "Create and track payer appeals.", AR),
			new Permission("adjustments.post", "Post Insurance Adjustments", "Post contractual and write-off adjustments.", AR),
			new Permission("ar.followup", "Manage Follow-up Queues", "Work aging AR and follow-up worklists.", AR),

			new Permission("reports.view", "View Financial Reports", "Access revenue, collections and payer-mix reports.", FINANCE),
			new Permission("kpi.view", "Track KPIs (DSO, Clean Claim Rate)", "Monitor Days Sales Outstanding, clean claim rate and more.", FINANCE),
			new Permission("reports.export", "Export Financial Summaries", "Export reports to CSV, Excel or PDF.", FINANCE),
			new Permission("dashboards.global", "View Global Financial Dashboards", "Organization-wide financial dashboards across all facilities.", FINANCE));

	public static final List<String> ALL_IDS = ALL.stream().map(Permission::id).toList();

	private PermissionCatalog() {
	}

	/** Returns the given IDs in catalog order, dropping unknown IDs and duplicates. */
	public static List<String> ordered(Collection<String> ids) {
		return ALL_IDS.stream().filter(ids::contains).toList();
	}

	/** Display label for a permission ID, falling back to the ID. */
	public static String label(String id) {
		return ALL.stream().filter(p -> p.id().equals(id)).findFirst().map(Permission::label).orElse(id);
	}
}
