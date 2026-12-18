package com.meonjeobom.security;

import com.meonjeobom.account.AccountService;
import com.meonjeobom.agent.CheckAgent;
import com.meonjeobom.buddy.BuddyService;
import com.meonjeobom.buddy.ParentMemory;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.push.Devices;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/** 탈퇴·부모님 등록 해제: DB와 메모리(사고·동의·건강·보험·통화·말벗·세션·기기)에서 그 사람 것을 모두 지운다 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Erasure {
    private final AccountService accounts;
    private final Profiles profiles;
    private final IncidentService incidents;
    private final CheckAgent calls;
    private final BuddyService buddy;
    private final ParentMemory memory;
    private final Sessions sessions;
    private final Devices devices;
    private final com.meonjeobom.state.FamilySettings settings;
    private final com.meonjeobom.recovery.RecoveryService recovery;
    private final com.meonjeobom.location.LocationService location;
    private final com.meonjeobom.recovery.BrainTraining brain;
    private final com.meonjeobom.recovery.HomeCheck homeCheck;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.CognitiveTrend cognitiveTrend;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.PrecursorTrend precursorTrend;
    private final com.meonjeobom.incident.LifeSignals signals;

    public void removeParent(long guardianId, long seniorId) {
        accounts.removeParent(guardianId, seniorId);
        forgetSenior(seniorId);
        log.info("부모님 등록 해제: 부모님 {} 데이터 삭제", seniorId);
    }

    public void deleteGuardian(long guardianId) {
        List<Long> alone = accounts.deleteGuardian(guardianId);
        alone.forEach(this::forgetSenior);
        sessions.deleteAll(Sessions.Kind.GUARDIAN, guardianId);
        devices.removeAll(Sessions.Kind.GUARDIAN.name(), guardianId);
        log.info("탈퇴: 자녀 {} (함께 지운 부모님 {}명)", guardianId, alone.size());
    }

    void forgetSenior(long seniorId) {
        incidents.forgetSenior(seniorId);
        profiles.forget(seniorId);
        calls.forget(seniorId);
        buddy.forget(seniorId);
        memory.forget(seniorId);
        settings.forget(seniorId);
        recovery.forget(seniorId);
        location.forget(seniorId);
        brain.forget(seniorId);
        homeCheck.forget(seniorId);
        if (cognitiveTrend != null) cognitiveTrend.forget(seniorId);   // 대화 패턴 (날짜·신호 종류)
        if (precursorTrend != null) precursorTrend.forget(seniorId);   // 통증 전조 (날짜·신호 종류)
        signals.forget(seniorId);
        sessions.deleteAll(Sessions.Kind.SENIOR, seniorId);
        devices.removeAll(Sessions.Kind.SENIOR.name(), seniorId);
    }
}
