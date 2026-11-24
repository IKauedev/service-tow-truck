package com.queuesystem.security;

import com.queuesystem.domain.Role;
import com.queuesystem.domain.User;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Security view of a {@link User}. Serializable: it is stored in the Redis session. */
public record AppUserDetails(String username, String displayName, String passwordHash, Role role, Set<String> locations)
        implements UserDetails {

    public static AppUserDetails of(User user) {
        return new AppUserDetails(user.username(), user.displayName(), user.passwordHash(), user.role(), user.locations());
    }

    public boolean canWorkIn(String locationId) {
        return role == Role.ADMIN || locations.contains(locationId);
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return username;
    }
}
