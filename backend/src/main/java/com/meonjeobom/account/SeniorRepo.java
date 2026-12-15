package com.meonjeobom.account;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SeniorRepo extends JpaRepository<Senior, Long> {
    Optional<Senior> findByLinkCode(String code);
    Optional<Senior> findByInviteCode(String code);
    boolean existsByLinkCode(String code);
    boolean existsByInviteCode(String code);
}
