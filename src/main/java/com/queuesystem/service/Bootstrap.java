package com.queuesystem.service;

import com.queuesystem.config.AppProperties;
import com.queuesystem.domain.Role;
import com.queuesystem.redis.UserRepository;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * On first start (empty Redis) creates the configured location and the first admin.
 * Without a configured password, a random one is generated and logged once.
 */
@Component
public class Bootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(Bootstrap.class);

    private final AppProperties props;
    private final LocationService locations;
    private final UserService users;
    private final UserRepository userRepository;

    public Bootstrap(AppProperties props, LocationService locations, UserService users, UserRepository userRepository) {
        this.props = props;
        this.locations = locations;
        this.users = users;
        this.userRepository = userRepository;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureDefaults();
    }

    public void ensureDefaults() {
        if (locations.list().isEmpty()) {
            var l = props.bootstrap().location();
            locations.save(l.id(), l.name(), l.zone(), l.queues());
            log.info("Created initial location '{}'", l.id());
        }
        if (userRepository.isEmpty()) {
            var admin = props.bootstrap().admin();
            String password = admin.password();
            boolean generated = password == null || password.isBlank();
            if (generated) {
                byte[] bytes = new byte[12];
                new SecureRandom().nextBytes(bytes);
                password = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            }
            users.save(admin.username(), "Administrator", password, Role.ADMIN, Set.of());
            if (generated) {
                log.warn("Created admin user '{}' with generated password: {} (change it after the first login)",
                        admin.username(), password);
            } else {
                log.info("Created admin user '{}'", admin.username());
            }
        }
    }
}
