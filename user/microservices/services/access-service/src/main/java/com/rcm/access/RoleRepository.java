package com.rcm.access;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class RoleRepository {

	private final JdbcClient jdbc;

	RoleRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** All roles in display order, each with permissions in catalog order. */
	List<Role> findAll() {
		Map<String, List<String>> perms = new LinkedHashMap<>();
		jdbc.sql("select role_id, permission_id from role_permission")
				.query(rs -> {
					perms.computeIfAbsent(rs.getString("role_id"), k -> new ArrayList<>()).add(rs.getString("permission_id"));
				});
		Map<String, List<String>> restrictions = new LinkedHashMap<>();
		jdbc.sql("select role_id, text from role_restriction order by role_id, position")
				.query(rs -> {
					restrictions.computeIfAbsent(rs.getString("role_id"), k -> new ArrayList<>()).add(rs.getString("text"));
				});
		return jdbc.sql("select id, name, description, color, locked from role order by sort_order, id")
				.query((rs, i) -> {
					String id = rs.getString("id");
					return new Role(id, rs.getString("name"), rs.getString("description"), rs.getString("color"),
							PermissionCatalog.ordered(perms.getOrDefault(id, List.of())),
							List.copyOf(restrictions.getOrDefault(id, List.of())), rs.getBoolean("locked"));
				})
				.list();
	}

	boolean isEmpty() {
		return jdbc.sql("select count(*) from role").query(Long.class).single() == 0;
	}

	void deleteAll() {
		jdbc.sql("delete from role").update();
	}

	void insertAll(List<Role> roles) {
		int order = 0;
		for (Role role : roles) {
			jdbc.sql("insert into role (id, name, description, color, locked, sort_order) values (?, ?, ?, ?, ?, ?)")
					.params(role.id(), role.name(), role.description(), role.color(), role.locked(), order++)
					.update();
			replacePermissions(role.id(), role.permissions());
			int position = 0;
			for (String text : role.restrictions()) {
				jdbc.sql("insert into role_restriction (role_id, position, text) values (?, ?, ?)")
						.params(role.id(), position++, text)
						.update();
			}
		}
	}

	void replacePermissions(String roleId, List<String> permissions) {
		jdbc.sql("delete from role_permission where role_id = ?").param(roleId).update();
		for (String permission : permissions) {
			jdbc.sql("insert into role_permission (role_id, permission_id) values (?, ?)").params(roleId, permission).update();
		}
	}
}
