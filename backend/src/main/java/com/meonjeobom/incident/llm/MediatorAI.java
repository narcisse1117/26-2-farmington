package com.meonjeobom.incident.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.incident.Incident;
import com.meonjeobom.incident.Model.Guardian;
import com.meonjeobom.incident.Model.RoleCard;
import com.meonjeobom.incident.tool.ToolBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 중재 에이전트의 AI 판단: 형제가 '못 해요'라고 하면, 그 사정과 각자의 거리·맡은 일을 보고 누구에게 다시 맡길지 Gemini 가 고른다.
 *
 * - Gemini 에는 이름·전화·주소를 보내지 않는다. 사람은 G1·G2, 역할은 R1·R2 로 부르고 관계·사는 구·거리만 보낸다.
 * - Gemini 는 고르기만 한다. 고른 답은 코드가 검사한다: 없는 사람·못 한다고 한 사람·이미 맡은 일·없던 숫자면 버리고 규칙대로 한다.
 * - 키가 없거나 실패하면 Optional.empty() → 규칙(맡은 일이 적고 먼 사람)이 그대로 남는다.
 */
@Component
public class MediatorAI {
    private static final Logger log = LoggerFactory.getLogger(MediatorAI.class);
    private static final Pattern TOKEN = Pattern.compile("\\{?([GR]\\d+)\\}?");

    /** assignTo: 이 역할을 맡길 사람 · giveDecliner: 못 한다고 한 사람에게 대신 제안할 역할 (없으면 null) · reason: 이름이 들어간 한 문장 */
    public record Proposal(long assignTo, Long giveDecliner, String reason) {}

    private final Explainer llm;
    private final ObjectMapper json = new ObjectMapper();

    public MediatorAI(Explainer llm) { this.llm = llm; }

    public boolean enabled() { return llm.enabled(); }

    public Optional<Proposal> reassign(Incident inc, RoleCard role, long decliner, List<Long> declined, String reason) {
        if (!enabled()) return Optional.empty();
        Map<String, Guardian> people = new LinkedHashMap<>();
        for (Guardian g : inc.family) people.put("G" + (people.size() + 1), g);
        Map<String, RoleCard> roles = new LinkedHashMap<>();
        for (RoleCard r : inc.roles()) roles.put("R" + (roles.size() + 1), r);
        String prompt = prompt(inc, people, roles, role, decliner, declined, reason);
        String answer = llm.askJson(prompt);
        if (answer == null) return Optional.empty();
        Optional<Proposal> p = check(answer, prompt, people, roles, role, decliner, declined);
        if (p.isEmpty()) log.info("중재 AI 답을 버리고 규칙대로 둠: {}", answer.length() > 200 ? answer.substring(0, 200) : answer);
        return p;
    }

    static String alias(Map<String, Guardian> people, Long id) {
        if (id == null) return "없음";
        return people.entrySet().stream().filter(e -> e.getValue().id() == id).map(Map.Entry::getKey).findFirst().orElse("없음");
    }

    static String prompt(Incident inc, Map<String, Guardian> people, Map<String, RoleCard> roles, RoleCard role,
                         long decliner, List<Long> declined, String reason) {
        StringBuilder b = new StringBuilder();
        b.append("너는 어르신이 다치신 뒤 흩어져 사는 형제들의 할 일을 나누는 '중재' 담당이다.\n")
                .append("형제 한 명이 맡은 일을 못 하게 됐다. 그 사정과 각자의 거리·맡은 일을 보고, 이 일을 누구에게 다시 제안할지 하나만 골라라.\n\n")
                .append("형제 (어머님 집 기준):\n");
        for (var e : people.entrySet()) {
            Guardian g = e.getValue();
            double km = ToolBox.kmFromSenior(inc, g);
            long load = inc.roles().stream().filter(r -> Objects.equals(r.assignee(), g.id()) && !"DONE".equals(r.state())).count();
            b.append("- ").append(e.getKey()).append(": ").append(g.relation()).append(", ").append(g.lives() == null ? "사는 곳 모름" : g.lives())
                    .append(km == Double.MAX_VALUE ? "" : ", " + Math.round(km) + "km").append(", 지금 맡은 일 ").append(load).append("개\n");
        }
        b.append("\n할 일:\n");
        for (var e : roles.entrySet()) {
            RoleCard r = e.getValue();
            String st = "DONE".equals(r.state()) ? "끝남" : r.assignee() != null ? "맡음: " + alias(people, r.assignee()) : "아직 맡은 사람 없음";
            b.append("- ").append(e.getKey()).append(": ").append(r.title()).append(" (").append(st).append(")\n");
        }
        String target = roles.entrySet().stream().filter(e -> e.getValue().roleId() == role.roleId()).map(Map.Entry::getKey).findFirst().orElse("?");
        b.append("\n못 하게 된 일: ").append(target).append("\n")
                .append("못 한다고 한 사람: ").append(alias(people, decliner)).append("\n")
                .append("그 사람이 남긴 사정: ").append(reason == null || reason.isBlank() ? "(적지 않음)" : reason.strip()).append("\n")
                .append("이 일을 이미 못 한다고 한 사람: ").append(declined.stream().map(id -> alias(people, id)).toList()).append("\n\n")
                .append("규칙: 이미 못 한다고 한 사람은 고르지 않는다. 사정에 적힌 내용(언제 되는지, 무엇은 할 수 있는지)을 가장 먼저 본다. ")
                .append("현장에 가야 하는 일은 가까운 사람, 서류·전화·연락은 먼 사람도 할 수 있다. 한 사람에게 일이 몰리지 않게 한다.\n")
                .append("못 한다고 한 사람이 사정상 할 수 있어 보이는 '아직 맡은 사람 없음' 일이 있으면 그 일을 대신 제안해도 된다.\n\n")
                .append("JSON 하나로만 답하라: {\"assignTo\":\"G?\",\"giveDecliner\":\"R?\" 또는 null,\"reason\":\"가족에게 보일 한 문장, 해요체, 60자 이내, 사람은 {G1}님처럼 쓰기\"}");
        return b.toString();
    }

    /** Gemini 답 검사. 하나라도 어긋나면 버린다 */
    static Optional<Proposal> check(String answer, String prompt, Map<String, Guardian> people, Map<String, RoleCard> roles,
                                    RoleCard role, long decliner, List<Long> declined) {
        JsonNode n;
        try { n = new ObjectMapper().readTree(answer.strip().replaceAll("^```(json)?|```$", "")); } catch (Exception e) { return Optional.empty(); }
        Guardian to = people.get(n.path("assignTo").asText("").replace("{", "").replace("}", ""));
        if (to == null || to.id() == decliner || declined.contains(to.id())) return Optional.empty();

        Long give = null;
        String r = n.path("giveDecliner").isNull() ? "" : n.path("giveDecliner").asText("").replace("{", "").replace("}", "");
        if (!r.isBlank() && !r.equalsIgnoreCase("null")) {
            RoleCard other = roles.get(r);
            if (other == null || other.roleId() == role.roleId() || other.assignee() != null || !"OPEN".equals(other.state())
                    || other.declined().contains(decliner)) return Optional.empty();
            give = other.roleId();
        }

        String reason = n.path("reason").asText("").strip();
        if (reason.isBlank() || reason.length() > 90) return Optional.empty();
        // 사람·역할 표시를 이름·일 이름으로 바꾼다. 모르는 표시가 있으면 버린다
        Matcher m = TOKEN.matcher(reason);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String t = m.group(1);
            // '{G2}님은'이든 '{G2}은'이든 '민수님은'이 되게
            boolean hasNim = reason.startsWith("님", m.end());
            String name = t.startsWith("G") ? (people.containsKey(t) ? people.get(t).name().substring(1) + (hasNim ? "" : "님") : null)
                    : (roles.containsKey(t) ? "'" + roles.get(t).title() + "'" : null);
            if (name == null) return Optional.empty();
            m.appendReplacement(out, Matcher.quoteReplacement(name));
        }
        m.appendTail(out);
        String text = out.toString();
        if (!Explainer.numbersWithin(text.replaceAll("[GR]\\d+", ""), prompt)) return Optional.empty();
        return Optional.of(new Proposal(to.id(), give, text));
    }
}
