package com.queuesystem.web;

import com.queuesystem.domain.User;
import com.queuesystem.service.UserService;
import com.queuesystem.web.Dtos.SaveUserRequest;
import com.queuesystem.web.Dtos.UserView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    @GetMapping
    public List<UserView> list() {
        return users.list().stream().map(UserView::of).toList();
    }

    /** Creates or updates. Omit {@code password} to keep the current one. */
    @PutMapping("/{username}")
    public UserView save(
            @PathVariable @Pattern(regexp = User.USERNAME_PATTERN) String username,
            @Valid @RequestBody SaveUserRequest request) {
        return UserView.of(users.save(username, request.displayName(), request.password(), request.role(),
                request.locations() == null ? Set.of() : request.locations()));
    }

    @DeleteMapping("/{username}")
    public ResponseEntity<Void> delete(@PathVariable String username) {
        users.delete(username);
        return ResponseEntity.noContent().build();
    }
}
