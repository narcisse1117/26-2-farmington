package com.meonjeobom.agent;

import com.meonjeobom.care.CareService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 자녀 앱에서 정한 시각(서울 시간)에 AI 안부전화를 건다.
 * 실제 전화는 번호를 등록한 가입 가구와 시연 가구 하나(demo.parent-id, 번호는 DEMO_PARENT_PHONE)에 간다.
 * 걸 때마다 발신 시간이 든다: 끄려면 자녀 앱에서 시간을 모두 지우거나 .env 에 CARE_AUTO_CALL=false.
 */
@Component
public class CallScheduler {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    private final CheckAgent agent;
    private final CareService care;
    private final boolean enabled;
    private final long parentId;
    /** 마지막으로 건 "날짜 시각" (같은 분에 두 번 걸지 않게) */
    private final AtomicReference<String> lastSlot = new AtomicReference<>("");

    public CallScheduler(CheckAgent agent, CareService care,
                         @Value("${care.auto-call:true}") boolean enabled,
                         @Value("${demo.parent-id:1}") long parentId) {
        this.agent = agent;
        this.care = care;
        this.enabled = enabled;
        this.parentId = parentId;
    }

    @Scheduled(initialDelay = 10_000, fixedDelay = 20_000)
    void tick() {
        if (enabled) tick(LocalDateTime.now(SEOUL));
    }

    /** 테스트에서 시각을 넣어 부른다 */
    void tick(LocalDateTime now) {
        String hhmm = now.format(HHMM);
        String slot = now.toLocalDate() + " " + hhmm;
        if (slot.equals(lastSlot.get())) return;
        boolean any = false;
        for (long id : care.householdIds()) {
            // 실제 전화는 번호를 등록한 가입 가구와 시연 가구 하나(parentId)에만 간다
            if (id != parentId && care.phoneOf(id).isEmpty()) continue;
            if (!care.callTimes(id).contains(hhmm)) continue;
            any = true;
            try {
                agent.call(id);
                care.note(id, "AI 안부전화", hhmm + " 정해진 안부전화 거는 중");
            } catch (RuntimeException e) {
                care.note(id, "AI 안부전화", hhmm + " 정해진 안부전화를 못 걸었어요 · " + e.getMessage());
            }
        }
        if (any) lastSlot.set(slot);
    }
}
