package com.talentflow_api.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "token_revocations")
@Getter
@Setter
@NoArgsConstructor
public class TokenRevocation {

    @Id
    @NotBlank @Size(max = 64) @Column(length = 64)
    private String jti;

    @NotNull @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @NotNull @Column(nullable = false)
    private Instant expiresAt;

    @NotNull @Column(nullable = false)
    private Instant revokedAt;
}
