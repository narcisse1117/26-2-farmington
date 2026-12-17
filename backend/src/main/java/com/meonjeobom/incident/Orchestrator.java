package com.meonjeobom.incident;

import com.meonjeobom.incident.Model.AgentKind;
import com.meonjeobom.incident.Model.RunState;
import com.meonjeobom.incident.engine.Playbook;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 종합 에이전트(오케스트레이터)를 화면에 보이게: 사고 종류를 무엇으로 정했는지(trigger), 고른 대응 순서(playbook),
 * 단계마다 누가 무엇을 기다려 움직이는지(steps·handoffs), 상황이 바뀌어 다시 짠 기록(events).
 * 실제 조율은 PlaybookRunner 가 하고, 여기는 그 상태를 읽어 설명만 만든다.
 */
public final class Orchestrator {
    public record StepView(String id, String agent, String agentLabel, String when, String whenLabel, List<String> needs, String state) {}

    /** from 의 결과(what)가 to 의 입력이 된다 */
    public record Handoff(String from, String fromLabel, String to, String toLabel, String what) {}

    public record View(String label, String headline, String trigger, String playbook, List<StepView> steps, List<Handoff> handoffs, List<String> events) {}

    public static final String TRIGGER = "orch.trigger", EVENTS = "orch.events";
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private Orchestrator() {}

    static String whenLabel(String when) {
        return switch (when) {
            case "OPEN" -> "사고가 열리면";
            case "DISCHARGE" -> "퇴원 통보가 오면";
            case "FOUND" -> "찾으면";
            case "HURT" -> "찾았는데 다치셨으면";
            case "PAIN" -> "'아파요'가 이어지면";
            default -> when;
        };
    }

    /** 두 에이전트 사이에 무엇이 넘어가는지 (플레이북의 needs 를 사람 말로) */
    static String what(AgentKind from, AgentKind to, String toStep) {
        if (toStep.endsWith("discharge") && from == AgentKind.CARE && to == AgentKind.COST) return "퇴원 후 돌볼 곳 후보";
        if (toStep.equals("decide")) return from == AgentKind.COST ? "선택지별 실부담" : "선택지와 권고";
        if (toStep.equals("prevent") && from == AgentKind.MEDIATOR) return "가족이 정한 회복 장소";
        if (toStep.equals("first") && from == AgentKind.PREVENT) return "감지한 위험 신호와 사고 종류";
        return switch (from) {
            case CARE -> to == AgentKind.MEDIATOR ? "병원·회복 계획" : "갈 병원과 입원 여부";
            case ADMIN -> to == AgentKind.COST ? "지원 제도·산정특례" : "신청할 제도와 마감";
            case COST -> "실부담 금액";
            case MEDIATOR -> "가족 역할과 결정";
            case PREVENT -> "재발 위험 신호";
        };
    }

    public static void trigger(Incident inc, String text) { inc.memo(TRIGGER, text); }

    @SuppressWarnings("unchecked")
    public static synchronized void event(Incident inc, String text) {
        Object o = inc.memo(EVENTS);
        List<String> list = o instanceof List<?> l ? new ArrayList<>((List<String>) l) : new ArrayList<>();
        list.add(LocalTime.now().format(HM) + " " + text);
        while (list.size() > 30) list.remove(0);
        inc.memo(EVENTS, list);
    }

    /** 종류를 바꿔 새 사고 객체가 생길 때 이어 쓴다 */
    static void carry(Incident from, Incident to) {
        if (from.memo(EVENTS) != null) to.memo(EVENTS, from.memo(EVENTS));
        if (from.memo(TRIGGER) != null) to.memo(TRIGGER, from.memo(TRIGGER));
    }

    @SuppressWarnings("unchecked")
    public static View view(Incident inc, boolean running) {
        Playbook pb = Playbook.load(inc.type());
        Map<String, RunState> states = inc.steps();
        Map<String, Playbook.Step> byId = new LinkedHashMap<>();
        pb.steps().forEach(s -> byId.put(s.id(), s));
        List<StepView> steps = new ArrayList<>();
        List<Handoff> handoffs = new ArrayList<>();
        Set<String> seenPairs = new HashSet<>();
        for (Playbook.Step s : pb.steps()) {
            RunState st = states.getOrDefault(s.id(), RunState.WAITING);
            List<String> needs = s.needs() == null ? List.of() : s.needs();
            steps.add(new StepView(s.id(), s.agent().name(), s.agent().label, s.on(), whenLabel(s.on()), needs, st.name()));
            for (String n : needs) {
                Playbook.Step from = byId.get(n);
                if (from == null || from.agent() == s.agent()) continue;
                if (!seenPairs.add(from.agent() + ">" + s.agent() + ":" + s.on())) continue;
                handoffs.add(new Handoff(from.agent().name(), from.agent().label, s.agent().name(), s.agent().label, what(from.agent(), s.agent(), s.id())));
            }
        }
        long done = steps.stream().filter(s -> s.state().equals("DONE") || s.state().equals("SKIPPED")).count();
        String headline;
        if (running) {
            List<String> now = steps.stream().filter(s -> s.state().equals("RUNNING")).map(StepView::agentLabel).distinct().toList();
            String who = now.isEmpty() ? "에이전트가 다음 단계를 준비하는 중이에요"
                    : now.size() == 1 ? now.get(0) + " 에이전트가 움직이는 중이에요"
                    : String.join("·", now) + " 에이전트가 동시에 움직이는 중이에요";
            headline = who + " · " + done + "/" + steps.size() + "단계";
        }
        else {
            Optional<String> next = pb.replanOn().stream().filter(e -> steps.stream().anyMatch(s -> s.when().equals(e) && s.state().equals("WAITING"))).findFirst();
            headline = next.map(e -> pb.label() + " 대응 " + done + "단계를 마쳤어요 · " + whenLabel(e) + " "
                            + steps.stream().filter(s -> s.when().equals(e)).count() + "단계를 더 해요")
                    .orElse(pb.label() + " 대응 " + done + "단계를 모두 마쳤어요");
        }
        Object ev = inc.memo(EVENTS);
        List<String> events = ev instanceof List<?> l ? List.copyOf((List<String>) l) : List.of();
        String trigger = Objects.requireNonNullElse(inc.memoText(TRIGGER), pb.label() + "로 시작");
        return new View("종합", headline, trigger, pb.label(), steps, handoffs, events);
    }
}
