package com.talentflow_api.auth.repository;

import com.talentflow_api.auth.domain.TokenRevocation;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TokenRevocationRepository extends JpaRepository<TokenRevocation, String> {}
