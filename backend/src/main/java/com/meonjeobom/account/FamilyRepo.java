package com.meonjeobom.account;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FamilyRepo extends JpaRepository<FamilyLink, Long> {
    List<FamilyLink> findBySeniorId(Long seniorId);
    List<FamilyLink> findByGuardianId(Long guardianId);
    boolean existsBySeniorIdAndGuardianId(Long seniorId, Long guardianId);
}
