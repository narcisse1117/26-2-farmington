package com.meonjeobom.incident.data;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.CareException;
import com.meonjeobom.care.CareService;
import com.meonjeobom.care.Views;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.calc.CoverageTagger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 평소에 등록해 두는 것: 가족(자녀 위치 포함), 동의, 건강, 보험.
 * 해커톤 범위에선 메모리에 둔다 (서버를 다시 켜면 시연 가구 값으로 돌아간다).
 * 시연 가구(demo.parent-id)는 resources/demo/fracture.json 값으로 채워 둔다.
 */
@Component
public class Profiles {
    private final CareService care;
    private final GeoData geo;
    private final JsonNode demo;
    private final long demoSeniorId;
    private final Map<Long, Consent> consents = new ConcurrentHashMap<>();
    private final Map<Long, Health> healths = new ConcurrentHashMap<>();
    private final Map<Long, List<Policy>> policies = new ConcurrentHashMap<>();
    private final Map<Long, Guardian> extraGuardians = new ConcurrentHashMap<>();

    public Profiles(CareService care, GeoData geo, ObjectMapper json, @Value("${demo.parent-id:1}") long demoSeniorId) {
        this.care = care;
        this.geo = geo;
        this.demoSeniorId = demoSeniorId;
        try (InputStream in = Profiles.class.getResourceAsStream("/demo/fracture.json")) {
            this.demo = json.readTree(in);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        resetDemo();
    }

    @org.springframework.beans.factory.annotation.Autowired private com.meonjeobom.state.StateStore store;

    /** 저장 모양: 가구별 동의·건강·보험 */
    public record Saved(Map<Long, Consent> consents, Map<Long, Health> healths, Map<Long, List<Policy>> policies) {}

    private void changed() {
        if (store != null) store.mark("profiles", () -> new Saved(Map.copyOf(consents), Map.copyOf(healths), Map.copyOf(policies)));
    }

    /** 서버가 켜지면 저장해 둔 동의·건강·보험을 되살린다 (없으면 시연 가구 처음 값) */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void restore() {
        if (store == null) return;
        store.load("profiles").ifPresent(node -> {
            try {
                Saved s = store.json().convertValue(node, Saved.class);
                if (s.consents() != null) consents.putAll(s.consents());
                if (s.healths() != null) healths.putAll(s.healths());
                if (s.policies() != null) policies.putAll(s.policies());
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(Profiles.class).warn("저장해 둔 동의·보험을 되살리지 못함: {}", e.toString());
            }
        });
    }

    public JsonNode demo() { return demo; }
    public long demoSeniorId() { return demoSeniorId; }

    /** 시연 가구를 대본 값으로 되돌린다 */
    public void resetDemo() {
        JsonNode c = demo.get("consent");
        consents.put(demoSeniorId, new Consent(true, c.get("health").asBoolean(), c.get("insurance").asBoolean(),
                c.get("callSummary").asBoolean(), Consent.NOTICE, LocalDateTime.now()));
        JsonNode h = demo.get("health");
        healths.put(demoSeniorId, new Health(texts(h.get("medicines")), texts(h.get("conditions")), texts(h.get("allergies")), h.path("hospital").asText(null),
                h.path("bloodType").asText(null), h.path("careGrade").asText(null)));
        policies.put(demoSeniorId, demoPolicies());
        changed();
        for (JsonNode g : demo.get("guardians"))
            extraGuardians.put(g.get("id").asLong(), new Guardian(g.get("id").asLong(), g.get("name").asText(), g.get("relation").asText(),
                    g.path("lives").asText(null), g.get("lat").asDouble(), g.get("lng").asDouble()));
    }

    public List<Policy> demoPolicies() {
        List<Policy> out = new ArrayList<>();
        long id = 1;
        for (JsonNode p : demo.get("policies")) {
            List<Coverage> cov = new ArrayList<>();
            for (JsonNode x : p.get("coverages"))
                cov.add(CoverageTagger.tag(new Coverage(x.get("name").asText(), x.get("amount").asLong(), x.get("unit").asText(), List.of())));
            JsonNode per = p.path("period");
            out.add(new Policy(id++, p.get("insurer").asText(), p.get("product").asText(), p.get("version").asText(), p.get("kind").asText(),
                    p.has("silsonGeneration") ? p.get("silsonGeneration").asInt() : null,
                    new Period(per.path("from").asText(null), per.path("to").asText(null)), true,
                    p.path("coverageCount").asInt(cov.size()), List.copyOf(cov), "시연용 예시"));
        }
        return List.copyOf(out);
    }

    // ---------- 가족 ----------
    public SeniorInfo senior(long seniorId) {
        Views.HouseholdView h = care.household(seniorId);
        Double lat = h.lat(), lng = h.lng();
        if (seniorId == demoSeniorId && lat == null) { lat = demo.at("/senior/lat").asDouble(); lng = demo.at("/senior/lng").asDouble(); }
        return new SeniorInfo(seniorId, h.name(), geo.guOf(lat, lng), lat, lng);
    }

    /** 등록된 자녀 + (시연 가구면) 대본의 형제. 위치는 대본에 있는 사람만 안다 */
    public List<Guardian> family(long seniorId) {
        Map<Long, Guardian> out = new LinkedHashMap<>();
        care.household(seniorId).guardians().forEach(p -> {
            Guardian known = extraGuardians.get(p.id());
            out.put(p.id(), known != null && known.name().equals(p.name()) ? known : new Guardian(p.id(), p.name(), p.role(), null, null, null));
        });
        if (seniorId == demoSeniorId)
            for (JsonNode g : demo.get("guardians")) out.putIfAbsent(g.get("id").asLong(), extraGuardians.get(g.get("id").asLong()));
        return List.copyOf(out.values());
    }

    // ---------- 동의 ----------
    public Consent consent(long seniorId) { return consents.computeIfAbsent(seniorId, id -> Consent.basicOnly()); }

    public Consent saveConsent(long seniorId, Boolean health, Boolean insurance, Boolean callSummary) {
        Consent old = consent(seniorId);
        Consent c = new Consent(true, health == null ? old.health() : health, insurance == null ? old.insurance() : insurance,
                callSummary == null ? old.callSummary() : callSummary, Consent.NOTICE, LocalDateTime.now());
        consents.put(seniorId, c);
        // 동의를 거두면 그 정보는 지운다 (숨기기만 하지 않음)
        if (!c.health()) healths.remove(seniorId);
        if (!c.insurance()) policies.remove(seniorId);
        changed();
        return c;
    }

    /** 부모님 등록 해제: 동의·건강·보험을 모두 지운다 */
    public void forget(long seniorId) {
        consents.remove(seniorId);
        healths.remove(seniorId);
        policies.remove(seniorId);
        changed();
    }

    /** 테스트·점검용: 동의와 상관없이 저장된 값 */
    public Health healthRaw(long seniorId) { return healths.get(seniorId); }

    public List<Policy> policiesRaw(long seniorId) { return policies.getOrDefault(seniorId, List.of()); }

    // ---------- 건강 (health 동의 필요) ----------
    public Health health(long seniorId) {
        if (!consent(seniorId).health()) throw new CareException("어머님이 약·지병 공유에 동의하지 않으셨어요");
        return healths.getOrDefault(seniorId, Health.empty());
    }

    public Health saveHealth(long seniorId, Health h) {
        if (!consent(seniorId).health()) throw new CareException("어머님이 약·지병 공유에 동의하지 않으셨어요");
        // 보내지 않은 칸(null)은 그대로 둔다
        Health old = healths.getOrDefault(seniorId, Health.empty());
        if (h.bloodType() != null && !h.bloodType().isBlank() && !Health.BLOOD.contains(h.bloodType())) throw new CareException("혈액형을 목록에서 골라 주세요");
        if (h.careGrade() != null && !h.careGrade().isBlank() && !Health.GRADES.contains(h.careGrade())) throw new CareException("장기요양 등급을 목록에서 골라 주세요");
        if (h.hospital() != null && h.hospital().length() > 40) throw new CareException("병원 이름은 40자까지 넣을 수 있어요");
        Health clean = new Health(h.medicines() == null ? old.medicines() : h.medicines(), h.conditions() == null ? old.conditions() : h.conditions(),
                h.allergies() == null ? old.allergies() : h.allergies(), h.hospital() == null ? old.hospital() : blank(h.hospital()),
                h.bloodType() == null ? old.bloodType() : blank(h.bloodType()), h.careGrade() == null ? old.careGrade() : blank(h.careGrade()));
        healths.put(seniorId, clean);
        changed();
        return clean;
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.strip(); }

    /** 사고 때 쓰는 값: 동의 안 했으면 빈 값 */
    public Health healthOrEmpty(long seniorId) { return consent(seniorId).health() ? healths.getOrDefault(seniorId, Health.empty()) : Health.empty(); }

    // ---------- 보험 (insurance 동의 필요) ----------
    public List<Policy> policies(long seniorId) {
        if (!consent(seniorId).insurance()) throw new CareException("어머님이 보험 공유에 동의하지 않으셨어요");
        return policies.getOrDefault(seniorId, List.of());
    }

    public List<Policy> policiesOrEmpty(long seniorId) { return consent(seniorId).insurance() ? policies.getOrDefault(seniorId, List.of()) : List.of(); }

    public List<Policy> savePolicies(long seniorId, List<Policy> list) {
        if (!consent(seniorId).insurance()) throw new CareException("어머님이 보험 공유에 동의하지 않으셨어요");
        policies.put(seniorId, List.copyOf(list));
        changed();
        return list;
    }

    private static List<String> texts(JsonNode arr) {
        List<String> out = new ArrayList<>();
        if (arr != null) arr.forEach(x -> out.add(x.asText()));
        return List.copyOf(out);
    }
}
