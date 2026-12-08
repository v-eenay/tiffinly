package com.progyan.tiffinly.common;

import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The single seeded branch and operator actor.
 *
 * <p>MVP has no login: the seeded ADMIN user is an audit actor, not a session.
 * Resolved once from the seeded rows so features do not repeat the lookup, but
 * every query still filters by branch id rather than assuming one branch.
 */
// Reads seeded rows, so Flyway must have migrated before this bean is created.
@DependsOn("flyway")
@Component
public class AppIdentity {

    private final String branchId;
    private final String actorId;

    public AppIdentity(JdbcTemplate jdbcTemplate) {
        this.branchId = jdbcTemplate.queryForObject(
                "SELECT id FROM branches ORDER BY created_at, id LIMIT 1", String.class);
        this.actorId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE role = 'ADMIN' ORDER BY created_at, id LIMIT 1", String.class);
    }

    public String branchId() {
        return branchId;
    }

    public String actorId() {
        return actorId;
    }
}
