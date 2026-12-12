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
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Local sessions for the functional-design demo people. Each login still selects exactly one role.
 * Disabled unless app.security.seed-demo-users is true (on in dev; in prod only with DEMO_ACCOUNTS_ENABLED=true,
 * and then only with a DEMO_PASSWORD other than the dev default).
 * Idempotent: existing accounts are left untouched. Accounts are linked to their HR employee once the KLx360
 * register is imported. The shared password comes from DEMO_PASSWORD (default only for local dev).
 */
@Component
@ConditionalOnProperty(prefix = "app.security", name = "seed-demo-users", havingValue = "true")
public class DevDemoUserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDemoUserSeeder.class);

    static final String DEV_DEFAULT_PASSWORD = "ChangeMe-dev-only";

    private static final List<DemoAccount> ACCOUNTS = List.of(
            new DemoAccount("adriana.esteves.00279@example.invalid", List.of(AppRole.EMPLOYEE)),
            new DemoAccount("adriana.ramos.01875@example.invalid", List.of(AppRole.MANAGER)),
            // Direct report of Adriana Ramos, predicted "likely to miss": receives the future mode reminder.
            new DemoAccount("diana.ferreira.02301@example.invalid", List.of(AppRole.EMPLOYEE)),
            new DemoAccount("pedro.almeida.luar.00030@example.invalid", List.of(AppRole.TRAINING, AppRole.FINANCE)));

    private final AppUserRepository appUserRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final PasswordEncoder passwordEncoder;
    private final LearningHubProperties properties;
    private final AppUserEmployeeLinker employeeLinker;
    private final Environment environment;

    public DevDemoUserSeeder(
            AppUserRepository appUserRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            PasswordEncoder passwordEncoder,
            LearningHubProperties properties,
            AppUserEmployeeLinker employeeLinker,
            Environment environment) {
        this.appUserRepository = appUserRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.employeeLinker = employeeLinker;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String password = properties.security().demoPassword();
        if (environment.acceptsProfiles(Profiles.of("prod"))
                && (password == null || password.isBlank() || DEV_DEFAULT_PASSWORD.equals(password))) {
            log.error(
                    "Demo accounts are enabled in prod but DEMO_PASSWORD is empty or the dev default: not seeding them");
            return;
        }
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
        employeeLinker.linkUnlinkedUsers();
    }

    private record DemoAccount(String email, List<AppRole> roles) {}
}
