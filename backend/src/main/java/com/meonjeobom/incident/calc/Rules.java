package com.meonjeobom.incident.calc;

import com.meonjeobom.incident.Model.IncidentType;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.*;

/** resources/rules/*.yml 을 읽어 둔 것. 금액·조건은 여기(규칙표)에서만 온다 */
public final class Rules {
    /** severe: 산정특례(중증 급여 본인부담 5%)가 적용되는 줄 */
    public record CostLine(String item, long total, String rule, int days, String support, boolean severe) {
        public CostLine(String item, long total, String rule, int days, String support) { this(item, total, rule, days, support, false); }
    }
    public record CostOption(String key, String title, String location, List<String> notes, List<CostLine> items) {}
    public record CostPlan(List<CostLine> base, String question, List<CostOption> options) {}
    public record SupportRule(String id, String name, long amount, long limit, List<String> when, String timing, String status, String source, String welfare) {}

    private final Map<IncidentType, CostPlan> cost = new EnumMap<>(IncidentType.class);
    private final List<SupportRule> support = new ArrayList<>();

    private static final Rules LOADED = new Rules();
    public static Rules get() { return LOADED; }

    @SuppressWarnings("unchecked")
    private Rules() {
        Map<String, Object> c = (Map<String, Object>) yaml("/rules/cost.yml");
        for (var e : c.entrySet()) {
            Map<String, Object> p = (Map<String, Object>) e.getValue();
            List<CostOption> options = new ArrayList<>();
            Map<String, Object> opts = (Map<String, Object>) p.getOrDefault("options", Map.of());
            for (var o : opts.entrySet()) {
                Map<String, Object> m = (Map<String, Object>) o.getValue();
                options.add(new CostOption(o.getKey(), (String) m.get("title"), (String) m.get("location"),
                        (List<String>) m.getOrDefault("notes", List.of()), lines(m.get("items"))));
            }
            cost.put(IncidentType.valueOf(e.getKey()), new CostPlan(lines(p.get("base")), (String) p.get("question"), options));
        }
        for (Map<String, Object> s : (List<Map<String, Object>>) yaml("/rules/support.yml")) {
            support.add(new SupportRule((String) s.get("id"), (String) s.get("name"), num(s.get("amount")), num(s.get("limit")),
                    (List<String>) s.getOrDefault("when", List.of()), (String) s.get("timing"), (String) s.get("status"), (String) s.get("source"),
                    (String) s.get("welfare")));
        }
    }

    public Optional<CostPlan> cost(IncidentType t) { return Optional.ofNullable(cost.get(t)); }
    public List<SupportRule> support() { return List.copyOf(support); }
    public long supportAmount(String id) {
        return support.stream().filter(s -> s.id().equals(id)).mapToLong(SupportRule::amount).findFirst().orElse(0);
    }
    public Optional<SupportRule> supportRule(String id) { return support.stream().filter(s -> s.id().equals(id)).findFirst(); }

    @SuppressWarnings("unchecked")
    private static List<CostLine> lines(Object o) {
        List<CostLine> out = new ArrayList<>();
        if (o != null) for (Map<String, Object> m : (List<Map<String, Object>>) o)
            out.add(new CostLine((String) m.get("item"), num(m.get("total")), (String) m.getOrDefault("rule", "NONE"),
                    (int) num(m.get("days")), (String) m.get("support"), Boolean.TRUE.equals(m.get("severe"))));
        return out;
    }

    private static long num(Object o) { return o == null ? 0 : ((Number) o).longValue(); }

    private static Object yaml(String path) {
        try (InputStream in = Rules.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("규칙표 없음: " + path);
            return new Yaml().load(in);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }
}
