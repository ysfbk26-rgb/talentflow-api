package com.talentflow_api.skills.repository;

import com.talentflow_api.skills.domain.EmployeeSkill;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmployeeSkillRepository
        extends JpaRepository<EmployeeSkill, UUID>, JpaSpecificationExecutor<EmployeeSkill> {

    @Query("""
            select es from EmployeeSkill es
            join fetch es.skill s
            join fetch s.category
            where es.employee.id = :employeeId
            order by s.name
            """)
    List<EmployeeSkill> findByEmployeeIdWithSkill(@Param("employeeId") UUID employeeId);

    @Override
    @EntityGraph(attributePaths = {"employee", "employee.primaryBusinessUnit", "skill", "skill.category"})
    List<EmployeeSkill> findAll(Specification<EmployeeSkill> specification);
}
