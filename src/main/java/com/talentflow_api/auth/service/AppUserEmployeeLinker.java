package com.talentflow_api.auth.service;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.imports.domain.ImportSourceType;
import com.talentflow_api.imports.service.ImportCompletedEvent;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Links accounts to HR employees by email (email-only identity rule) once the HR register has been imported.
 * An employee is linked to at most one account.
 */
@Component
public class AppUserEmployeeLinker {

    private static final Logger log = LoggerFactory.getLogger(AppUserEmployeeLinker.class);

    private final AppUserRepository appUserRepository;
    private final EmployeeIdentityResolver identityResolver;

    public AppUserEmployeeLinker(AppUserRepository appUserRepository, EmployeeIdentityResolver identityResolver) {
        this.appUserRepository = appUserRepository;
        this.identityResolver = identityResolver;
    }

    @EventListener
    @Transactional
    public void onImportCompleted(ImportCompletedEvent event) {
        if (event.sourceType() == ImportSourceType.HR_REGISTER
                || event.sourceType() == ImportSourceType.CONTRACT_HISTORY) {
            linkUnlinkedUsers();
        }
    }

    @Transactional
    public int linkUnlinkedUsers() {
        int linked = 0;
        for (AppUser user : appUserRepository.findByEmployeeIsNull()) {
            var employee = identityResolver.findUnique(user.getEmail());
            if (employee.isPresent()
                    && !appUserRepository.existsByEmployeeId(employee.get().getId())) {
                user.setEmployee(employee.get());
                appUserRepository.save(user);
                linked++;
            }
        }
        if (linked > 0) {
            log.info("Linked {} account(s) to HR employees", linked);
        }
        return linked;
    }
}
