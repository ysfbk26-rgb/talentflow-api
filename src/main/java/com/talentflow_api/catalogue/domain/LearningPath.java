package com.talentflow_api.catalogue.domain;

import com.talentflow_api.common.domain.AuditableEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "learning_paths")
@Getter
@Setter
@NoArgsConstructor
public class LearningPath extends AuditableEntity {

    @NotBlank @Size(max = 32) @Column(nullable = false, unique = true, length = 32)
    private String pathCode;

    @NotBlank @Size(max = 250) @Column(nullable = false, length = 250)
    private String name;

    @OneToMany(mappedBy = "learningPath", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequenceNo")
    private List<LearningPathModule> modules = new ArrayList<>();
}
