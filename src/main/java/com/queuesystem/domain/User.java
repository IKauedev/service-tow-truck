package com.queuesystem.domain;

import java.util.Set;

/**
 * Staff account.
 *
 * @param locations locations an ATTENDANT may work in (ignored for ADMIN)
 */
public record User(String username, String displayName, String passwordHash, Role role, Set<String> locations) {

    public static final String USERNAME_PATTERN = "[a-z0-9._-]{3,40}";

    public User {
        locations = Set.copyOf(locations);
    }

    public boolean canWorkIn(String locationId) {
        return role == Role.ADMIN || locations.contains(locationId);
    }
}
