package com.meonjeobom.api;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.Model.Guardian;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.state.FamilySettings;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 자녀 앱 설정: 안 받으면 다시 걸기 · 긴급 연락 받는 순서 · 응답 없으면 넘기기 */
@RestController
@RequestMapping("/api/guardian/parents/{seniorId}/settings")
@RequiredArgsConstructor
public class FamilySettingsController {
    static final Set<Integer> RETRY = Set.of(0, 5, 10, 30);
    static final Set<Integer> HANDOFF = Set.of(3, 5, 10, 15);
    private final FamilySettings settings;
    private final Profiles profiles;
    @Value("${care.retry-minutes:10}") private int defaultRetry = 10;

    public record View(int retryMinutes, List<Long> contactOrder, List<String> contactNames, int handoffMinutes) {}

    @GetMapping
    public View get(@PathVariable long seniorId) { return view(seniorId); }

    @PutMapping
    public View put(@PathVariable long seniorId, @RequestBody FamilySettings.Settings body) {
        View now = view(seniorId);
        Integer retry = body.retryMinutes() == null ? now.retryMinutes() : body.retryMinutes();
        Integer handoff = body.handoffMinutes() == null ? now.handoffMinutes() : body.handoffMinutes();
        List<Long> order = body.contactOrder() == null ? now.contactOrder() : body.contactOrder();
        if (!RETRY.contains(retry)) throw new CareException("다시 걸기는 안 함·5분·10분·30분 중에서 골라 주세요");
        if (!HANDOFF.contains(handoff)) throw new CareException("넘기기는 3분·5분·10분·15분 중에서 골라 주세요");
        Set<Long> family = new HashSet<>(profiles.family(seniorId).stream().map(Guardian::id).toList());
        if (order.size() != family.size() || !family.equals(new HashSet<>(order))) throw new CareException("연락 순서에는 가족이 한 번씩 모두 들어가야 해요");
        settings.save(seniorId, new FamilySettings.Settings(retry, List.copyOf(order), handoff));
        return view(seniorId);
    }

    View view(long seniorId) {
        List<Guardian> family = profiles.family(seniorId);
        Map<Long, String> names = new java.util.HashMap<>();
        family.forEach(g -> names.put(g.id(), g.name()));
        FamilySettings.Settings s = settings.of(seniorId).orElse(null);
        List<Long> order = s != null && s.contactOrder() != null && new HashSet<>(s.contactOrder()).equals(names.keySet())
                ? s.contactOrder() : family.stream().map(Guardian::id).toList();
        return new View(s != null && s.retryMinutes() != null ? s.retryMinutes() : defaultRetry, order,
                order.stream().map(names::get).toList(), s != null && s.handoffMinutes() != null ? s.handoffMinutes() : 5);
    }
}
