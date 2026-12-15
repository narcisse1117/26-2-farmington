package com.meonjeobom.account;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 부모님 한 분 ↔ 자녀 한 명. 다자녀면 줄이 여러 개 */
@Entity
@Table(name = "family_link")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FamilyLink {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long seniorId;
    private Long guardianId;
    /** 자녀가 본 관계: 딸, 아들, 며느리 … */
    private String relation;
    private LocalDateTime createdAt;

    FamilyLink(Long seniorId, Long guardianId, String relation) {
        this.seniorId = seniorId;
        this.guardianId = guardianId;
        this.relation = relation;
        this.createdAt = LocalDateTime.now();
    }
}
