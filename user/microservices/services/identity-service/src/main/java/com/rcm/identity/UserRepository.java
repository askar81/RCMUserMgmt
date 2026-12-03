package com.rcm.identity;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.rcm.identity.Model.AppUser;

@Repository
class UserRepository {

	private static final String COLUMNS = """
			id, username, first_name, last_name, email, employee_id, department, role_id, status, created_at,
			online, all_clients, password_hash, password_changed_at""";

	private final JdbcClient jdbc;

	UserRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Serializes user changes across every instance of this service until the transaction ends, so rules
	 * spanning several users ("at least one active Admin") can't be broken by concurrent requests.
	 */
	void lockForUpdate() {
		jdbc.sql("select pg_advisory_xact_lock(7340001)").query(rs -> {
			// The lock is the side effect; the (void) result is ignored.
		});
	}

	/** Newest first, matching the directory's default order. */
	List<AppUser> findAll() {
		Map<String, List<String>> clients = new HashMap<>();
		jdbc.sql("select user_id, client_code from user_client order by client_code")
				.query(rs -> {
					clients.computeIfAbsent(rs.getString("user_id"), k -> new ArrayList<>()).add(rs.getString("client_code"));
				});
		return jdbc.sql("select " + COLUMNS + " from app_user order by created_at desc, id")
				.query((rs, i) -> map(rs, clients.getOrDefault(rs.getString("id"), List.of())))
				.list();
	}

	Optional<AppUser> findById(String id) {
		return jdbc.sql("select " + COLUMNS + " from app_user where id = ?").param(id)
				.query((rs, i) -> map(rs, clientsOf(rs.getString("id"))))
				.optional();
	}

	Optional<AppUser> findByUsername(String username) {
		return jdbc.sql("select " + COLUMNS + " from app_user where lower(username) = lower(?)").param(username.trim())
				.query((rs, i) -> map(rs, clientsOf(rs.getString("id"))))
				.optional();
	}

	boolean isEmpty() {
		return jdbc.sql("select count(*) from app_user").query(Long.class).single() == 0;
	}

	void insert(AppUser u) {
		jdbc.sql("insert into app_user (" + COLUMNS + ") values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
				.params(u.id(), u.username(), u.firstName(), u.lastName(), u.email(), u.employeeId(), u.department(),
						u.roleId(), u.status(), ts(u.createdAt()), u.online(), u.allClients(), u.passwordHash(),
						ts(u.passwordChangedAt()))
				.update();
		replaceClients(u.id(), u.clientCodes());
	}

	void updateProfile(AppUser u) {
		jdbc.sql("""
				update app_user set username = ?, first_name = ?, last_name = ?, email = ?, employee_id = ?,
				department = ?, role_id = ?, all_clients = ? where id = ?""")
				.params(u.username(), u.firstName(), u.lastName(), u.email(), u.employeeId(), u.department(),
						u.roleId(), u.allClients(), u.id())
				.update();
		replaceClients(u.id(), u.clientCodes());
	}

	void updateStatus(String id, String status) {
		jdbc.sql("update app_user set status = ?, online = (online and ? = 'Active') where id = ?")
				.params(status, status, id)
				.update();
	}

	void updatePassword(String id, String hash, Instant changedAt) {
		jdbc.sql("update app_user set password_hash = ?, password_changed_at = ? where id = ?")
				.params(hash, ts(changedAt), id)
				.update();
	}

	void delete(String id) {
		jdbc.sql("delete from app_user where id = ?").param(id).update();
	}

	void deleteAll() {
		jdbc.sql("delete from app_user").update();
	}

	private void replaceClients(String userId, List<String> codes) {
		jdbc.sql("delete from user_client where user_id = ?").param(userId).update();
		for (String code : codes) {
			jdbc.sql("insert into user_client (user_id, client_code) values (?, ?)").params(userId, code).update();
		}
	}

	private List<String> clientsOf(String userId) {
		return jdbc.sql("select client_code from user_client where user_id = ? order by client_code")
				.param(userId).query(String.class).list();
	}

	private static AppUser map(ResultSet rs, List<String> clients) throws SQLException {
		Timestamp changed = rs.getTimestamp("password_changed_at");
		return new AppUser(rs.getString("id"), rs.getString("username"), rs.getString("first_name"),
				rs.getString("last_name"), rs.getString("email"), rs.getString("employee_id"), rs.getString("department"),
				rs.getString("role_id"), rs.getString("status"), rs.getTimestamp("created_at").toInstant(),
				rs.getBoolean("online"), rs.getBoolean("all_clients"), List.copyOf(clients),
				rs.getString("password_hash"), changed == null ? null : changed.toInstant());
	}

	private static Timestamp ts(Instant instant) {
		return instant == null ? null : Timestamp.from(instant);
	}
}
