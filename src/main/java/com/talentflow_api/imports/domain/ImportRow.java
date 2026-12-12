package com.talentflow_api.imports.domain;

import com.talentflow_api.common.domain.AppendOnlyEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(
        name = "import_rows",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_import_rows_batch_row",
                    columnNames = {"batch_id", "source_row_number"})
        })
@Getter
@Setter
@NoArgsConstructor
public class ImportRow extends AppendOnlyEntity {

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false)
    private ImportBatch batch;

    @Column(nullable = false)
    private int sourceRowNumber;

    @NotNull @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String rawPayload;

    @NotNull @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ImportDisposition disposition;

    @Size(max = 64) @Column(length = 64)
    private String diagnosticCode;

    @Column(length = 4000)
    private String diagnosticMessage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "learning_activity_id")
    private LearningActivity learningActivity;
}
