package com.talentflow_api.auth.service;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.domain.Role;
import com.talentflow_api.auth.domain.UserRole;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.auth.repository.RoleRepository;
import com.talentflow_api.auth.repository.UserRoleRepository;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.config.LearningHubProperties;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Local sessions for the functional-design demo people. Each login still selects exactly one role.
 * Disabled unless app.security.seed-demo-users is true.
 */
@Component
@ConditionalOnProperty(prefix = "app.security", name = "seed-demo-users", havingValue = "true")
public class DevDemoUserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDemoUserSeeder.class);

    private static final List<DemoAccount> ACCOUNTS = List.of(
            new DemoAccount("adriana.esteves.00279@example.invalid", List.of(AppRole.EMPLOYEE)),
            new DemoAccount("adriana.ramos.01875@example.invalid", List.of(AppRole.MANAGER)),
            new DemoAccount("pedro.almeida.luar.00030@example.invalid", List.of(AppRole.TRAINING, AppRole.FINANCE)));

    private final AppUserRepository appUserRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final PasswordEncoder passwordEncoder;
    private final LearningHubProperties properties;

    public DevDemoUserSeeder(
            AppUserRepository appUserRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            PasswordEncoder passwordEncoder,
            LearningHubProperties properties) {
        this.appUserRepository = appUserRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String password = properties.security().demoPassword();
        for (DemoAccount account : ACCOUNTS) {
            if (appUserRepository.existsByEmailIgnoreCase(account.email())) {
                continue;
            }
            AppUser user = new AppUser();
            user.setEmail(account.email());
            user.setPasswordHash(passwordEncoder.encode(password));
            user.setEnabled(true);
            appUserRepository.save(user);
            for (AppRole roleCode : account.roles()) {
                Role role = roleRepository
                        .findByCode(roleCode)
                        .orElseThrow(() -> new IllegalStateException("Missing seeded role " + roleCode));
                UserRole assignment = new UserRole();
                assignment.setUser(user);
                assignment.setRole(role);
                assignment.setGrantedAt(Instant.now());
                userRoleRepository.save(assignment);
            }
            log.info("Seeded dev demo user {}", account.email());
        }
    }

    private record DemoAccount(String email, List<AppRole> roles) {}
}
