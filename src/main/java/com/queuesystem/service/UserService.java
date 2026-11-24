package com.queuesystem.service;

import com.queuesystem.domain.ErrorCode;
import com.queuesystem.domain.QueueException;
import com.queuesystem.domain.Role;
import com.queuesystem.domain.User;
import com.queuesystem.redis.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    private final UserRepository users;
    private final LocationService locations;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository users, LocationService locations, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.locations = locations;
        this.passwordEncoder = passwordEncoder;
    }

    public List<User> list() {
        return users.findAll();
    }

    public User get(String username) {
        return users.findByUsername(username)
                .orElseThrow(() -> QueueException.notFound(ErrorCode.USER_NOT_FOUND, username));
    }

    /**
     * Creates or updates a user. {@code password} may be null on update to keep the
     * current one; it is required for new users.
     */
    public User save(String username, String displayName, String password, Role role, Set<String> locationIds) {
        var existing = users.findByUsername(username);
        if (existing.isEmpty() && (password == null || password.isBlank())) {
            throw new QueueException(ErrorCode.INVALID_REQUEST, "Password is required for a new user");
        }
        locationIds.forEach(locations::get);
        if (existing.isPresent() && existing.get().role() == Role.ADMIN && role != Role.ADMIN) {
            ensureAnotherAdmin(username);
        }
        String hash = password == null || password.isBlank()
                ? existing.get().passwordHash()
                : passwordEncoder.encode(password);
        User user = new User(username, displayName, hash, role, role == Role.ADMIN ? Set.of() : locationIds);
        users.save(user);
        return user;
    }

    public void delete(String username) {
        User user = get(username);
        if (user.role() == Role.ADMIN) {
            ensureAnotherAdmin(username);
        }
        users.delete(username);
    }

    private void ensureAnotherAdmin(String username) {
        boolean another = users.findAll().stream()
                .anyMatch(u -> u.role() == Role.ADMIN && !u.username().equals(username));
        if (!another) {
            throw new QueueException(ErrorCode.LAST_ADMIN, "Cannot remove the last administrator", Map.of("user", username));
        }
    }
}
