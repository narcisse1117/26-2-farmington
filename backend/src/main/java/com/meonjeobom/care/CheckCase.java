package com.meonjeobom.care;

import lombok.Getter;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/** 확인 건. 무응답·이상 신호·'도와주세요'·사고 징후가 생기면 열리고, 누군가 확인하면 닫힌다. */
@Getter
public class CheckCase {
    private final long id;
    private final long householdId;
    private final CaseKind kind;
    private final LocalDateTime openedAt = LocalDateTime.now();

    CaseStage stage;
    CaseResult result;
    LocalDateTime closedAt;
    /** 자녀 id → 응답. 등록 순서 유지 */
    final Map<Long, FamilyAnswer> family = new LinkedHashMap<>();
    /** 지금 직접 거는 중인 자녀 (중복 연락 막기) */
    Long tryingGuardianId;
    String helperReport;
    boolean helperDeclined;

    CheckCase(long id, long householdId, CaseKind kind, CaseStage stage) {
        this.id = id;
        this.householdId = householdId;
        this.kind = kind;
        this.stage = stage;
    }


    public boolean isOpen() { return stage != CaseStage.CLOSED; }
}
