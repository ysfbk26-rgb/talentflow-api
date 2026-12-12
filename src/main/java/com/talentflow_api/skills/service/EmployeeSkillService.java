package com.talentflow_api.skills.service;

import com.talentflow_api.common.error.DomainException;
import com.talentflow_api.common.error.ResourceNotFoundException;
import com.talentflow_api.common.security.AppRole;
import com.talentflow_api.common.security.CurrentUser;
import com.talentflow_api.organization.domain.Employee;
import com.talentflow_api.organization.repository.EmployeeRepository;
import com.talentflow_api.organization.service.EmployeeAccessPolicy;
import com.talentflow_api.organization.service.EmployeeIdentityResolver;
import com.talentflow_api.organization.service.EmployeeScope;
import com.talentflow_api.skills.domain.EmployeeSkill;
import com.talentflow_api.skills.domain.Skill;
import com.talentflow_api.skills.domain.SkillCategory;
import com.talentflow_api.skills.domain.SkillProficiencyLevel;
import com.talentflow_api.skills.dto.CreateCustomSkillRequest;
import com.talentflow_api.skills.dto.EmployeeSkillDto;
import com.talentflow_api.skills.dto.EmployeeSkillsResponse;
import com.talentflow_api.skills.dto.SkillCatalogResponse;
import com.talentflow_api.skills.dto.SkillCategoryDto;
import com.talentflow_api.skills.dto.SkillDirectoryEntryDto;
import com.talentflow_api.skills.dto.SkillDirectoryResponse;
import com.talentflow_api.skills.dto.SkillDto;
import com.talentflow_api.skills.dto.UpdateMySkillsRequest;
import com.talentflow_api.skills.repository.EmployeeSkillRepository;
import com.talentflow_api.skills.repository.SkillCategoryRepository;
import com.talentflow_api.skills.repository.SkillRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MySkills: the shared skill catalog, each employee's self-declared board and the role-scoped views of it. Every
 * employee edits only their own board; per-employee reads follow EmployeeAccessPolicy (out-of-scope employees are
 * reported as absent, like GET /employees/{id}); the directory is for MANAGER (team) and TRAINING (everyone).
 */
@Service
@Transactional(readOnly = true)
public class EmployeeSkillService {

    private final SkillCategoryRepository categoryRepository;
    private final SkillRepository skillRepository;
    private final EmployeeSkillRepository employeeSkillRepository;
    private final EmployeeRepository employeeRepository;
    private final EmployeeIdentityResolver identityResolver;
    private final EmployeeAccessPolicy accessPolicy;

    public EmployeeSkillService(
            SkillCategoryRepository categoryRepository,
            SkillRepository skillRepository,
            EmployeeSkillRepository employeeSkillRepository,
            EmployeeRepository employeeRepository,
            EmployeeIdentityResolver identityResolver,
            EmployeeAccessPolicy accessPolicy) {
        this.categoryRepository = categoryRepository;
        this.skillRepository = skillRepository;
        this.employeeSkillRepository = employeeSkillRepository;
        this.employeeRepository = employeeRepository;
        this.identityResolver = identityResolver;
        this.accessPolicy = accessPolicy;
    }

    public SkillCatalogResponse getCatalog(String query) {
        String needle = query == null || query.isBlank() ? null : normalize(query);
        Map<UUID, List<SkillDto>> byCategory = new HashMap<>();
        for (Skill skill : skillRepository.findAllWithCategory()) {
            if (needle == null || skill.getNormalizedName().contains(needle)) {
                byCategory
                        .computeIfAbsent(skill.getCategory().getId(), id -> new ArrayList<>())
                        .add(SkillDto.from(skill));
            }
        }
        List<SkillCategoryDto> categories = new ArrayList<>();
        for (SkillCategory category : categoryRepository.findAllByOrderByDisplayOrderAscNameAsc()) {
            List<SkillDto> skills = byCategory.getOrDefault(category.getId(), List.of());
            if (needle == null || !skills.isEmpty()) {
                categories.add(new SkillCategoryDto(
                        category.getId(), category.getName(), category.getSlug(), category.getDisplayOrder(), skills));
            }
        }
        return new SkillCatalogResponse(categories);
    }

    @Transactional
    public SkillDto createCustomSkill(CreateCustomSkillRequest request, CurrentUser user) {
        String name = String.join(" ", request.name().strip().split("\\s+"));
        if (name.isEmpty()) {
            throw new DomainException("skill-name-required", HttpStatus.BAD_REQUEST, "A skill name is required");
        }
        String normalized = normalize(name);
        return skillRepository
                .findByNormalizedName(normalized)
                .map(SkillDto::from)
                .orElseGet(() -> {
                    SkillCategory category = categoryRepository
                            .findById(request.categoryId())
                            .orElseThrow(() -> new ResourceNotFoundException("Skill category", request.categoryId()));
                    Skill skill = new Skill();
                    skill.setCategory(category);
                    skill.setName(name);
                    skill.setNormalizedName(normalized);
                    skill.setCustom(true);
                    skill.setCreatedByUserId(user.id());
                    return SkillDto.from(skillRepository.save(skill));
                });
    }

    public EmployeeSkillsResponse getMySkills(CurrentUser user) {
        return toResponse(currentEmployee(user));
    }

    @Transactional
    public EmployeeSkillsResponse replaceMySkills(UpdateMySkillsRequest request, CurrentUser user) {
        Employee employee = currentEmployee(user);
        Map<UUID, SkillProficiencyLevel> wanted = new LinkedHashMap<>();
        request.skills().forEach(item -> wanted.put(item.skillId(), item.proficiencyLevel()));

        Map<UUID, Skill> skills = new HashMap<>();
        skillRepository.findAllById(wanted.keySet()).forEach(skill -> skills.put(skill.getId(), skill));
        if (skills.size() != wanted.size()) {
            throw new DomainException(
                    "skill-not-found", HttpStatus.BAD_REQUEST, "One or more skills do not exist in the catalog");
        }

        List<EmployeeSkill> removed = new ArrayList<>();
        Map<UUID, EmployeeSkill> existing = new HashMap<>();
        for (EmployeeSkill current : employeeSkillRepository.findByEmployeeIdWithSkill(employee.getId())) {
            UUID skillId = current.getSkill().getId();
            SkillProficiencyLevel level = wanted.get(skillId);
            if (level == null) {
                removed.add(current);
            } else {
                existing.put(skillId, current);
                if (current.getProficiencyLevel() != level) {
                    current.setProficiencyLevel(level);
                }
            }
        }
        employeeSkillRepository.deleteAll(removed);

        List<EmployeeSkill> added = new ArrayList<>();
        wanted.forEach((skillId, level) -> {
            if (!existing.containsKey(skillId)) {
                EmployeeSkill employeeSkill = new EmployeeSkill();
                employeeSkill.setEmployee(employee);
                employeeSkill.setSkill(skills.get(skillId));
                employeeSkill.setProficiencyLevel(level);
                added.add(employeeSkill);
            }
        });
        employeeSkillRepository.saveAll(added);
        employeeSkillRepository.flush();
        return toResponse(employee);
    }

    @Transactional
    public EmployeeSkillsResponse markMyProfileReviewed(CurrentUser user) {
        Employee employee = currentEmployee(user);
        employee.setSkillsReviewedAt(Instant.now());
        return toResponse(employeeRepository.save(employee));
    }

    public EmployeeSkillsResponse getEmployeeSkills(UUID employeeId, CurrentUser user) {
        Employee employee = employeeRepository
                .findById(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", employeeId));
        if (!EmployeeAccessPolicy.allows(accessPolicy.scopeFor(user), employee)) {
            // Same answer as GET /employees/{id}: identifiers outside the session scope cannot be probed.
            throw new ResourceNotFoundException("Employee", employeeId);
        }
        return toResponse(employee);
    }

    /** Skills of one employee for the Employee 360 payload (access already checked by the caller). */
    public List<EmployeeSkillDto> skillsOf(UUID employeeId) {
        return employeeSkillRepository.findByEmployeeIdWithSkill(employeeId).stream()
                .map(EmployeeSkillDto::from)
                .toList();
    }

    public SkillDirectoryResponse getSkillsDirectory(
            UUID categoryId, UUID skillId, SkillProficiencyLevel level, String query, CurrentUser user) {
        if (!user.hasRole(AppRole.MANAGER) && !user.hasRole(AppRole.TRAINING)) {
            throw new AccessDeniedException("The skills directory is limited to managers and the training team");
        }
        EmployeeScope scope = accessPolicy.scopeFor(user);
        List<EmployeeSkill> rows =
                employeeSkillRepository.findAll(directorySpecification(scope, categoryId, skillId, level, query));
        Map<UUID, List<EmployeeSkill>> byEmployee = new LinkedHashMap<>();
        rows.stream()
                .sorted((a, b) -> {
                    int byName = a.getEmployee()
                            .getFullName()
                            .compareToIgnoreCase(b.getEmployee().getFullName());
                    return byName != 0
                            ? byName
                            : a.getSkill()
                                    .getName()
                                    .compareToIgnoreCase(b.getSkill().getName());
                })
                .forEach(row -> byEmployee
                        .computeIfAbsent(row.getEmployee().getId(), id -> new ArrayList<>())
                        .add(row));
        List<SkillDirectoryEntryDto> entries = byEmployee.values().stream()
                .map(EmployeeSkillService::toDirectoryEntry)
                .toList();
        String scopeName = scope instanceof EmployeeScope.All ? "ALL" : "TEAM";
        return new SkillDirectoryResponse(scopeName, entries.size(), entries);
    }

    static Specification<EmployeeSkill> directorySpecification(
            EmployeeScope scope, UUID categoryId, UUID skillId, SkillProficiencyLevel level, String query) {
        return (root, criteria, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            Join<EmployeeSkill, Employee> employee = root.join("employee");
            Join<EmployeeSkill, Skill> skill = root.join("skill");
            predicates.add(cb.isTrue(employee.get("active")));
            switch (scope) {
                case EmployeeScope.All ignored -> {}
                case EmployeeScope.Team team -> {
                    Join<Employee, Employee> manager = employee.join("manager", JoinType.LEFT);
                    predicates.add(cb.or(
                            cb.equal(employee.get("id"), team.managerId()),
                            cb.equal(manager.get("id"), team.managerId())));
                }
                case EmployeeScope.Self self -> predicates.add(cb.equal(employee.get("id"), self.employeeId()));
                case EmployeeScope.Nobody ignored -> predicates.add(cb.disjunction());
            }
            if (categoryId != null) {
                predicates.add(cb.equal(skill.get("category").get("id"), categoryId));
            }
            if (skillId != null) {
                predicates.add(cb.equal(skill.get("id"), skillId));
            }
            if (level != null) {
                predicates.add(cb.equal(root.get("proficiencyLevel"), level));
            }
            if (query != null && !query.isBlank()) {
                String like = "%" + normalize(query) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(employee.get("fullName")), like),
                        cb.like(cb.lower(employee.get("jobTitle")), like)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static SkillDirectoryEntryDto toDirectoryEntry(List<EmployeeSkill> rows) {
        Employee employee = rows.getFirst().getEmployee();
        return new SkillDirectoryEntryDto(
                employee.getId(),
                employee.getFullName(),
                employee.getJobTitle(),
                employee.getPrimaryBusinessUnit() == null
                        ? null
                        : employee.getPrimaryBusinessUnit().getCanonicalName(),
                employee.getSkillsReviewedAt(),
                rows.stream().map(EmployeeSkillDto::from).toList());
    }

    private EmployeeSkillsResponse toResponse(Employee employee) {
        return new EmployeeSkillsResponse(
                employee.getId(), employee.getFullName(), employee.getSkillsReviewedAt(), skillsOf(employee.getId()));
    }

    private Employee currentEmployee(CurrentUser user) {
        return identityResolver
                .findUnique(user.email())
                .orElseThrow(() -> new DomainException(
                        "employee-not-linked",
                        HttpStatus.CONFLICT,
                        "Your account is not linked to exactly one employee record"));
    }

    static String normalize(String value) {
        return value.strip().toLowerCase(Locale.ROOT);
    }
}
