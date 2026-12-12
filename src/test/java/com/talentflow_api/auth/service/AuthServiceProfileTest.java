package com.talentflow_api.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.talentflow_api.auth.domain.AppUser;
import com.talentflow_api.auth.domain.Role;
import com.talentflow_api.auth.domain.UserRole;
import com.talentflow_api.auth.repository.AppUserRepository;
import com.talentflow_api.auth.security.JwtCurrentUser;
import com.talentflow_api.auth.security.JwtService;
import com.talentflow_api.auth.web.CurrentUserResponse;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.organization.domain.BusinessUnit;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;

class AuthServiceProfileTest {

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final EmployeeIdentityResolver resolver = mock(EmployeeIdentityResolver.class);
    private final AuthService service =
            new AuthService(mock(AuthenticationManager.class), users, mock(JwtService.class), resolver);

    private static UserRole assignment(AppUser user, AppRole code) {
        Role role = new Role();
        role.setCode(code);
        UserRole assignment = new UserRole();
        assignment.setUser(user);
        assignment.setRole(role);
        assignment.setId(UUID.randomUUID());
        return assignment;
    }

    @Test
    void meReturnsSelectedRoleAssignedRolesAndResolvedEmployee() {
        AppUser user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setEmail("pedro.almeida.luar.00030@example.invalid");
        user.getRoleAssignments().add(assignment(user, AppRole.TRAINING));
        user.getRoleAssignments().add(assignment(user, AppRole.FINANCE));
        Employee manager = new Employee();
        manager.setId(UUID.randomUUID());
        manager.setFullName("Diana Barros");
        BusinessUnit unit = new BusinessUnit();
        unit.setCanonicalName("Corporate Services");
        Employee pedro = new Employee();
        pedro.setId(UUID.randomUUID());
        pedro.setFullName("Pedro Almeida Luar");
        pedro.setJobTitle("Training Manager");
        pedro.setPrimaryBusinessUnit(unit);
        pedro.setManager(manager);
        pedro.setActive(true);
        when(users.findWithRolesAndEmployeeById(user.getId())).thenReturn(Optional.of(user));
        when(resolver.findUnique(user.getEmail())).thenReturn(Optional.of(pedro));

        CurrentUserResponse me =
                service.currentProfile(new JwtCurrentUser(user.getId(), user.getEmail(), AppRole.FINANCE));

        assertThat(me.role()).isEqualTo(AppRole.FINANCE);
        assertThat(me.assignedRoles()).containsExactly(AppRole.TRAINING, AppRole.FINANCE);
        assertThat(me.employee().fullName()).isEqualTo("Pedro Almeida Luar");
        assertThat(me.employee().businessUnit()).isEqualTo("Corporate Services");
        assertThat(me.employee().managerName()).isEqualTo("Diana Barros");
    }

    @Test
    void meWithoutHrEmployeeHasNoLinkedEmployee() {
        AppUser user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setEmail("security.it@example.invalid");
        user.getRoleAssignments().add(assignment(user, AppRole.TRAINING));
        when(users.findWithRolesAndEmployeeById(user.getId())).thenReturn(Optional.of(user));

        CurrentUserResponse me =
                service.currentProfile(new JwtCurrentUser(user.getId(), user.getEmail(), AppRole.TRAINING));

        assertThat(me.employee()).isNull();
        assertThat(me.assignedRoles()).containsExactly(AppRole.TRAINING);
    }
}
