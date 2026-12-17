package com.meonjeobom.push;

import com.meonjeobom.incident.Incident;
import com.meonjeobom.incident.Model.Guardian;
import com.meonjeobom.incident.Model.TimelineItem;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 사고 진행 기록에 새 줄이 생기면 가족에게 푸시.
 * - 사고가 열림 → 연 사람 빼고 모두
 * - 중재(가족 조율) 에이전트의 말 (역할 나눔·다시 제안·결정 필요·확정·연락 사다리) → 모두
 * - 가족이 한 일·쓴 말 → 그 사람 빼고 모두
 * - 치료·비용·행정·예방 에이전트의 결과는 앱 화면에서 보고, 푸시는 보내지 않는다 (금액·병명이 잠금 화면에 뜨지 않게)
 */
@Slf4j
@Component
public class Notifier {
    /** devices: 만들 때 등록돼 있던 받을 기기 수 (0이면 앱이 아직 기기 등록을 안 한 것) */
    public record Sent(long incidentId, List<Long> to, PushSender.Push push, int devices) {}

    private static final Set<String> QUIET_AGENTS = Set.of("CARE", "COST", "ADMIN", "PREVENT");
    private final PushSender sender;
    private final Devices devices;
    // 사고 객체마다 (종류를 바꾸면 같은 번호의 새 객체가 생기고 기록이 처음부터 다시 쌓인다)
    private final Map<Incident, Integer> seen = Collections.synchronizedMap(new WeakHashMap<>());
    private final Deque<Sent> recent = new ConcurrentLinkedDeque<>();
    private final ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();

    public Notifier(PushSender sender, Devices devices) {
        this.sender = sender;
        this.devices = devices;
    }

    /** 서버를 다시 켜서 되살린 사고: 이미 보낸 줄은 다시 보내지 않는다 */
    public void restored(Incident inc) { seen.put(inc, inc.timeline().size()); }

    public void reset() { seen.clear(); }

    /** 최근 보낸(보내려 한) 푸시. 개발자 도구·테스트용 */
    public List<Sent> recent() { return List.copyOf(recent); }

    public void scan(Incident inc) {
        List<TimelineItem> t = inc.timeline();
        int from;
        synchronized (this) {
            from = seen.getOrDefault(inc, 0);
            if (from >= t.size()) return;
            seen.put(inc, t.size());
        }
        for (int i = from; i < t.size(); i++) {
            Plan p = plan(inc, i, t.get(i));
            if (p == null || p.to().isEmpty()) continue;
            Sent s = new Sent(inc.id, p.to(), p.push(), deviceCount(p.to()));
            recent.addFirst(s);
            while (recent.size() > 50) recent.pollLast();
            if (sender.enabled()) pool.submit(() -> deliver(s));
        }
    }

    /** 사고 기록이 아닌 알림 (회복 기록 '아파요' 등): 바로 보낸다 */
    public void direct(List<Long> to, String title, String body, String tag, Map<String, String> data) {
        if (to.isEmpty()) return;
        Sent s = new Sent(0, to, new PushSender.Push(title, cut(body), tag, data), deviceCount(to));
        recent.addFirst(s);
        while (recent.size() > 50) recent.pollLast();
        if (sender.enabled()) pool.submit(() -> deliver(s));
    }

    record Plan(List<Long> to, PushSender.Push push) {}

    Plan plan(Incident inc, int index, TimelineItem item) {
        String senior = inc.senior.name();
        Map<String, String> data = Map.of("kind", "INCIDENT", "incidentId", String.valueOf(inc.id), "seniorId", String.valueOf(inc.senior.id()));
        String tag = "incident-" + inc.id;
        Guardian author = inc.family.stream().filter(g -> g != null && g.name().equals(item.who())).findFirst().orElse(null);
        List<Long> everyone = inc.family.stream().filter(Objects::nonNull).map(Guardian::id).toList();
        List<Long> others = author == null ? everyone : everyone.stream().filter(id -> id != author.id()).toList();
        if (index == 0 && item.text().endsWith("사고 대응을 열었어요") && com.meonjeobom.incident.IncidentService.CALL_WATCH.equals(item.who()))
            // 안부전화 에이전트가 연 사고: 119가 먼저. 들은 증상은 잠금 화면에 띄우지 않는다
            return new Plan(everyone, new PushSender.Push(senior + (inc.type().admitted || inc.type() == com.meonjeobom.incident.Model.IncidentType.MISSING ? " · 응급 신호" : " · 살펴볼 신호"),
                    (inc.memo("warning") instanceof com.meonjeobom.incident.Model.Warning w && com.meonjeobom.incident.CallWatchAgent.CHAT_VIA.equals(w.via())
                            ? "말벗 봄이와 대화하다 위험 신호를 들었어요" : "AI 안부전화에서 위험 신호를 들었어요") + ". " + switch (inc.type()) {
                        case MISSING -> "길을 잃으셨을 수 있어요 · 지금 전화해 계신 곳을 확인해 주세요";
                        case COGNITIVE -> "기억·판단 변화가 보여요 · 오늘 연락드리고 검진을 함께 정해요";
                        case ISOLATION -> "마음이 힘드신 것 같아요 · 오늘 꼭 연락드려 주세요";
                        default -> "부모님께 119를 먼저 안내했어요 · 바로 연락해 보세요";
                    }, tag, data));
        if (index == 0 && item.text().endsWith("사고 대응을 열었어요")) {
            String body = (author != null ? author.name() + "님이 " : item.who() + "에서 ") + inc.type().label + " 사고 대응을 열었어요. 할 일을 확인해 주세요";
            return new Plan(others, new PushSender.Push(senior + " · " + inc.type().label, body, tag, data));
        }
        if (QUIET_AGENTS.contains(item.who())) return null;
        if ("MEDIATOR".equals(item.who())) {
            if (item.text().startsWith("마감 ")) return null; // 마감 정리는 화면에서
            return new Plan(everyone, new PushSender.Push(senior + " · 가족 조율", cut(item.text()), tag, data));
        }
        if (author != null) return new Plan(others, new PushSender.Push(senior + " · " + author.name(), cut(item.text()), tag, data));
        return null;
    }

    void deliver(Sent s) {
        try {
            List<String> tokens = devices.of("GUARDIAN", s.to());
            if (tokens.isEmpty()) { log.info("푸시 받을 기기가 없음 (자녀 {}): 앱이 기기 등록을 했는지 확인", s.to()); return; }
            for (String dead : sender.send(tokens, s.push())) devices.remove(dead);
        } catch (RuntimeException e) {
            log.warn("푸시 실패: {}", e.toString());
        }
    }

    private int deviceCount(List<Long> to) {
        try { return devices.of("GUARDIAN", to).size(); } catch (RuntimeException e) { return 0; }
    }

    static String cut(String s) { return s.length() > 90 ? s.substring(0, 89) + "…" : s; }
}
