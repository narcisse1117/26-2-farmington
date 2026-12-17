package com.meonjeobom.incident.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.incident.Incident;
import com.meonjeobom.incident.Model.AgentKind;
import com.meonjeobom.incident.Model.AgentLane;
import com.meonjeobom.incident.Model.Rehab;
import com.meonjeobom.incident.engine.PlaybookRunner.ToolPicker;

import java.time.LocalDate;
import java.util.*;

/**
 * 선택 도구를 Gemini가 고른다 (함수 고르기). 보내는 것: 사고 종류·입원 여부·회복 장소·달·건강 정보 동의 여부·다른 에이전트의 한 줄(비용 제외).
 * 이름·주소·전화·금액은 보내지 않는다. 답은 후보 이름과 이유만 받고, 후보 밖 이름은 PlaybookRunner 가 버린다. 실패하면 전부 쓴다.
 */
public class ToolPickerAI implements ToolPicker {
    /** 도구가 하는 일 (Gemini 에게 보여 주는 설명) */
    static final Map<String, String> WHAT = Map.ofEntries(
            Map.entry("homeHazards", "집 안 낙상 위험 점검표 (집으로 돌아갈 때 쓸모)"),
            Map.entry("durElderly", "복용약 노인주의·병용금기 점검 (약을 드실 때)"),
            Map.entry("accidentSpots", "집 근처 노인 보행사고 잦은 곳 (밖에 다니실 때)"),
            Map.entry("coldShelter", "가까운 한파쉼터 (겨울·추위)"),
            Map.entry("missingPrevent", "실종 예방: 지문 사전등록·배회감지기"),
            Map.entry("recoveryWatch", "퇴원 뒤 회복 기록 지켜보기"));

    private final Explainer llm;
    private final ObjectMapper json = new ObjectMapper();

    public ToolPickerAI(Explainer llm) { this.llm = llm; }

    @Override
    public List<Pick> pick(Incident inc, AgentKind agent, List<String> candidates) {
        if (llm == null || !llm.available()) return null;
        StringBuilder ctx = new StringBuilder();
        ctx.append("사고: ").append(inc.type().label).append(inc.admitted() ? " (입원)" : " (입원 안 함)").append('\n');
        ctx.append("달: ").append(LocalDate.now().getMonthValue()).append("월\n");
        if (inc.memo("rehab") instanceof Rehab r && r.chosen() != null) ctx.append("가족이 정한 회복 장소: ").append(r.chosen()).append('\n');
        ctx.append("복용약 정보 공유: ").append(inc.consent.health() && !inc.health.medicines().isEmpty() ? "있음" : "없음").append('\n');
        for (AgentLane l : inc.lanes())
            if (l.agent() != AgentKind.COST && l.headline() != null && !l.headline().contains("원")) ctx.append("- ").append(l.label()).append(": ").append(l.headline()).append('\n');
        StringBuilder cand = new StringBuilder();
        for (String c : candidates) cand.append("- ").append(c).append(": ").append(WHAT.getOrDefault(c, c)).append('\n');
        String answer = llm.askJson("너는 어르신 사고 뒤 '" + agent.label + "' 에이전트다. 아래 상황에서 지금 쓸 도구를 후보에서 골라라. "
                + "상황에 맞지 않는 도구는 빼라 (예: 요양병원으로 가시면 집 낙상 점검은 나중). 적어도 하나는 고른다. "
                + "JSON 으로만 답하라: {\"tools\":[{\"name\":\"후보 이름\",\"why\":\"25자 이내 이유\"}]}\n상황:\n" + ctx + "후보:\n" + cand);
        if (answer == null) return null;
        try {
            JsonNode n = json.readTree(answer).path("tools");
            List<Pick> out = new ArrayList<>();
            for (JsonNode t : n) {
                String why = t.path("why").asText("");
                out.add(new Pick(t.path("name").asText(), why.length() > 40 ? why.substring(0, 40) : why));
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }
}
