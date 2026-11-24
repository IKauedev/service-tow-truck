package com.queuesystem.security;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** Used in {@code @PreAuthorize("@locationAccess.canWork(authentication, #locationId)")}. */
@Component("locationAccess")
public class LocationAccess {

    public boolean canWork(Authentication authentication, String locationId) {
        return authentication != null
                && authentication.getPrincipal() instanceof AppUserDetails user
                && user.canWorkIn(locationId);
    }
}
