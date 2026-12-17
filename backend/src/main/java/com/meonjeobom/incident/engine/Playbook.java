package com.meonjeobom.incident.engine;

import com.meonjeobom.incident.Model.AgentKind;
import com.meonjeobom.incident.Model.IncidentType;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 사고 종류 하나가 에이전트 5명을 어떤 순서로 돌리는지. resources/playbooks/*.yml (필드 설명은 fracture.yml 맨 위) */
public record Playbook(IncidentType type, String label, boolean admitted, String first, List<Step> steps, List<String> replanOn) {

    public static final String OPEN = "OPEN";

    /** optional: tools 가운데 에이전트(Gemini)가 상황을 보고 뺄 수 있는 것. 고르지 못하면 전부 쓴다 */
    public record Step(String id, AgentKind agent, List<String> tools, List<String> needs, boolean blocking, String skipIf, String on, List<String> optional) {
        public Step(String id, AgentKind agent, List<String> tools, List<String> needs, boolean blocking, String skipIf, String on) {
            this(id, agent, tools, needs, blocking, skipIf, on, List.of());
        }
    }

    public List<Step> stepsOn(String event) { return steps.stream().filter(s -> s.on().equals(event)).toList(); }

    @SuppressWarnings("unchecked")
    public static Playbook load(IncidentType type) {
        String path = "/playbooks/" + type.name().toLowerCase() + ".yml";
        try (InputStream in = Playbook.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("플레이북 없음: " + path);
            Map<String, Object> y = new Yaml().load(in);
            List<Step> steps = new ArrayList<>();
            for (Map<String, Object> s : (List<Map<String, Object>>) y.get("steps")) {
                steps.add(new Step((String) s.get("id"), AgentKind.valueOf((String) s.get("agent")),
                        list(s.get("tools")), list(s.get("needs")), Boolean.TRUE.equals(s.get("blocking")),
                        (String) s.get("skipIf"), s.get("when") == null ? OPEN : (String) s.get("when"), list(s.get("optional"))));
            }
            return new Playbook(IncidentType.valueOf((String) y.get("type")), (String) y.get("label"),
                    Boolean.TRUE.equals(y.get("admitted")), (String) y.get("first"), List.copyOf(steps), list(y.get("replanOn")));
        } catch (IOException e) {
            throw new IllegalStateException("플레이북을 읽지 못함: " + path, e);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> list(Object o) { return o == null ? List.of() : List.copyOf((List<String>) o); }
}
