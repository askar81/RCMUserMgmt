package com.rcm.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.rcm.identity.Model.AppUser;

/** Demo users, used on first start without legacy data and by "Reset demo data". No passwords are seeded. */
final class SeedUsers {

	private SeedUsers() {
	}

	static List<AppUser> users(Instant now) {
		// Client codes match the demo clients in RCM Charge's Client Dictionary (DEMO, DEMO2); null = all clients.
		List<String> all = null;
		return List.of(
				user("u-1001", "admin", "Priya", "Raman", "Administration", "admin", true, true, now.minus(days(420)), all),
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

	private static Duration days(long d) {
		return Duration.ofDays(d);
	}

	private static AppUser user(String id, String username, String first, String last, String dept, String roleId,
			boolean active, boolean online, Instant createdAt, List<String> clientCodes) {
		String email = (first + "." + last).toLowerCase().replace("'", "") + "@rcmhealth.com";
		return new AppUser(id, username, first, last, email, "EMP-" + id.substring(2), dept, roleId,
				active ? AppUser.ACTIVE : AppUser.INACTIVE, createdAt, active && online, clientCodes == null,
				clientCodes == null ? List.of() : clientCodes, null, null);
	}
}
