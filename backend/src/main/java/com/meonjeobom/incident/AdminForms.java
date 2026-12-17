package com.meonjeobom.incident;

import com.meonjeobom.incident.Model.Facts;
import com.meonjeobom.incident.Model.Health;
import com.meonjeobom.incident.calc.Rules;
import com.meonjeobom.incident.llm.Explainer;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 행정 에이전트의 신청서 초안. 받을 수 있는 제도(support.yml) 가운데 신청이 필요한 것(forms.yml)을 고르고,
 * 칸은 코드가 아는 값으로 채운다. 주민번호·연락처·계좌는 저장하지 않으니 비워 두고 가족이 직접 적는다.
 * 신청 사유는 템플릿으로 만들고, Gemini 가 있으면 신청서 문체로 다듬는다 (이름·새 숫자는 넣지 않게 검사).
 */
public final class AdminForms {
    public record Field(String label, String value, boolean mine) {}

    /**
     * sentBy·sentAt·receipt: 가족이 승인해 행정 에이전트가 대신 보낸 기록 (시연: 실제 기관에는 나가지 않고 접수번호도 '시연-'으로 시작).
     * submittedBy·submittedAt: 가족이 직접 냈다고 누른 기록
     */
    public record FormView(String formId, String title, String office, String how, String deadline, List<Field> fields,
                           List<String> attachments, String reason, boolean aiWritten, String submittedBy, String submittedAt,
                           String sentBy, String sentAt, String receipt, List<Basis> basis) {}

    /** 근거 원문 (복지로 · 한국사회보장정보원 중앙부처복지서비스에서 코드가 찾아 그대로 인용) */
    public record Basis(String text, String source, String link) {}

    /** 근거 찾기에 쓰는 원문 모음 (스프링이 넣어 준다. 없으면 근거 없이) */
    static volatile com.meonjeobom.incident.data.Welfare welfare;
    public static void welfare(com.meonjeobom.incident.data.Welfare w) { welfare = w; }

    /** 신청서마다 근거 원문 2개: 규칙표에 복지로 ID가 있으면 그 서비스 안에서, 없으면 전체에서 */
    static List<Basis> basis(Template t, Incident inc) {
        var w = welfare;
        if (w == null) return List.of();
        String id = Rules.get().support().stream().filter(r -> r.id().equals(t.id())).map(Rules.SupportRule::welfare).filter(Objects::nonNull).findFirst().orElse(null);
        String query = t.title() + " " + inc.type().label + " " + (inc.admitted() ? "입원 수술 부상 질병" : "") + " 대상 신청";
        return w.search(query, id, 2).stream()
                .map(p -> new Basis(p.text(), "복지로 · 한국사회보장정보원 중앙부처복지서비스 · " + p.serviceName() + " (" + p.serviceId() + ")", p.link())).toList();
    }

    public record Template(String id, String title, String office, String how, String deadline, List<String> needs,
                    List<String> fields, List<String> attachments, String reason) {}

    private static final List<Template> TEMPLATES = load();
    private static final Set<String> GRADED = Set.of("1등급", "2등급", "3등급", "4등급", "5등급", "인지지원등급");

    private AdminForms() {}

    /** supportPrograms 와 같은 기준으로 이 사고에 맞는 제도 */
    static Set<String> flags(Incident inc) {
        Set<String> flags = new HashSet<>();
        if (inc.admitted()) flags.add("admitted");
        if (inc.dischargeDate() != null) flags.add("discharge");
        flags.add(inc.type().name().toLowerCase());
        return flags;
    }

    public static boolean graded(Health h) { return h != null && h.careGrade() != null && GRADED.contains(h.careGrade()); }

    /** 지금 만들 수 있는 신청서 */
    public static List<Template> applicable(Incident inc) {
        Set<String> flags = flags(inc);
        Set<String> support = new HashSet<>();
        for (Rules.SupportRule r : Rules.get().support()) if (r.when().stream().anyMatch(flags::contains)) support.add(r.id());
        List<Template> out = new ArrayList<>();
        for (Template t : TEMPLATES) {
            if (!support.contains(t.id())) continue;
            if (t.needs().contains("discharge") && inc.dischargeDate() == null) continue;
            if (t.needs().contains("ungraded") && graded(inc.health)) continue;
            out.add(t);
        }
        return out;
    }

    public static List<FormView> build(Incident inc, Explainer explainer) {
        List<FormView> out = new ArrayList<>();
        for (Template t : applicable(inc)) {
            Map<String, String> v = values(inc);
            List<Field> fields = new ArrayList<>();
            for (String key : t.fields()) fields.add(field(key, v));
            String template = fill(t.reason(), v);
            List<Basis> basis = basis(t, inc);
            String reason = template;
            boolean ai = false;
            String cacheKey = "formReason:" + t.id() + ":" + Integer.toHexString(template.hashCode());
            String cached = inc.memoText(cacheKey);
            if (cached != null) { reason = cached; ai = true; }
            else if (explainer != null && explainer.enabled()) {
                String polished = polish(explainer, template, inc.senior.name(), basis);
                if (polished != null) { inc.memo(cacheKey, polished); reason = polished; ai = true; }
            }
            String done = inc.memoText("formDone:" + t.id());
            String[] sent = inc.memoText("formSent:" + t.id()) == null ? null : inc.memoText("formSent:" + t.id()).split("\\|");
            out.add(new FormView(t.id(), t.title(), t.office(), t.how(), t.deadline(), fields, t.attachments(), reason, ai,
                    done == null ? null : done.split("\\|")[0], done == null ? null : done.split("\\|")[1],
                    sent == null ? null : sent[0], sent == null ? null : sent[1], sent == null ? null : sent[2], basis));
        }
        return out;
    }

    /**
     * 가족이 승인 → 행정 에이전트가 대신 보냄 (시연). 실제 기관 연동은 기관 전자신청 API·본인 인증이 필요해 여기서는 보내지 않고,
     * 무엇을 어디로 보낼지와 접수 기록만 남긴다. 돌려주는 값: [제도 이름, 접수번호]
     */
    public static String[] approve(Incident inc, String formId, String who) {
        Template t = applicable(inc).stream().filter(x -> x.id().equals(formId)).findFirst()
                .orElseThrow(() -> new com.meonjeobom.care.CareException("이 사고에 없는 신청서예요: " + formId));
        if (inc.memoText("formSent:" + formId) != null) throw new com.meonjeobom.care.CareException("이미 대신 보냈어요");
        long n = inc.memo("formSeq") instanceof Number l ? l.longValue() + 1 : 1; // 되살리면 Integer 로 올 수 있다
        inc.memo("formSeq", n);
        String receipt = "시연-" + LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("MMdd")) + "-" + inc.id + "-" + n;
        inc.memo("formSent:" + formId, who + "|" + LocalDateTime.now().withNano(0) + "|" + receipt);
        return new String[]{t.title().replace(" 신청서", ""), receipt, t.office()};
    }

    /** 가족이 '냈어요'를 누름 */
    public static String submit(Incident inc, String formId, String who) {
        Template t = applicable(inc).stream().filter(x -> x.id().equals(formId)).findFirst()
                .orElseThrow(() -> new com.meonjeobom.care.CareException("이 사고에 없는 신청서예요: " + formId));
        inc.memo("formDone:" + formId, who + "|" + LocalDateTime.now().withNano(0));
        return t.title().replace(" 신청서", "");
    }

    static String polish(Explainer explainer, String template, String seniorName) { return polish(explainer, template, seniorName, List.of()); }

    /** 검색한 근거 원문(근거 인용 검색)을 같이 주고, 그 제도의 지원 대상 표현에 맞춰 다듬게 한다. 숫자는 원문(template)에 있는 것만 허용 */
    static String polish(Explainer explainer, String template, String seniorName, List<Basis> basis) {
        String ctx = basis.isEmpty() ? "" : "\n제도 원문(복지로) — 이 표현에 맞추되 원문에 없는 자격·금액을 지어내지 마라:\n"
                + String.join("\n", basis.stream().map(b -> "- " + b.text()).toList());
        String answer = explainer.ask("아래는 어르신 가족이 내는 복지 신청서의 '신청 사유'다. 공문서에 맞는 '~습니다' 문체로 두세 문장, 150자 이내로 다듬어라. "
                + "사실과 숫자는 그대로 두고 새 사실·새 숫자·사람 이름을 넣지 마라. 따옴표 없이 문장만 답하라.\n원문: " + template + ctx);
        if (answer == null) return null;
        String s = answer.strip().replace("\n", " ");
        String bare = seniorName.split(" ")[0];
        if (s.isEmpty() || s.length() > 220 || !Explainer.numbersWithin(s, template) || s.contains(bare)) return null;
        return s;
    }

    static Map<String, String> values(Incident inc) {
        Map<String, String> v = new HashMap<>();
        Facts f = inc.facts();
        v.put("senior", inc.senior.name());
        v.put("area", inc.senior.gu() == null ? null : "서울 " + inc.senior.gu());
        // 신청인은 보호자. 안부전화·위치 에이전트가 먼저 연 사고면 비워 두고 가족이 직접 적게 한다.
        boolean byFamily = inc.family.stream().anyMatch(g -> g.id() == inc.openedById);
        v.put("applicant", byFamily ? inc.openedBy : null);
        v.put("incident", inc.type().label + " · " + inc.openedAt.toLocalDate());
        v.put("type", inc.type().label);
        String hospital = inc.first() != null && inc.first().chosen() != null ? inc.first().chosen() : inc.hospital();
        v.put("hospital", hospital);
        v.put("admitted", inc.admitted() ? "입원" : "통원");
        LocalDate d = inc.dischargeDate();
        v.put("discharge", d == null ? null : d.toString());
        v.put("dischargeText", d == null ? null : d.getMonthValue() + "월 " + d.getDayOfMonth() + "일");
        v.put("estimate", f == null ? null : man(f.estimate()));
        v.put("net", f == null ? null : man(f.net()));
        Health h = inc.health;
        v.put("grade", h == null || h.careGrade() == null ? "없음" : h.careGrade());
        v.put("conditions", inc.consent.health() && h != null && h.conditions() != null && !h.conditions().isEmpty() ? String.join(", ", h.conditions()) : null);
        return v;
    }

    static Field field(String key, Map<String, String> v) {
        return switch (key) {
            case "senior" -> new Field("대상자", v.get("senior"), false);
            case "area" -> new Field("사는 곳", v.get("area"), false);
            case "rrn" -> new Field("주민등록번호", null, true);
            case "phone" -> new Field("연락처", null, true);
            case "account" -> new Field("지원금 받을 계좌", null, true);
            case "applicant" -> new Field("신청인 (보호자)", v.get("applicant"), v.get("applicant") == null);
            case "incident" -> new Field("사고", v.get("incident"), false);
            case "hospital" -> new Field("병원", v.get("hospital"), false);
            case "admitted" -> new Field("치료", v.get("admitted"), false);
            case "discharge" -> new Field("퇴원 예정일", v.get("discharge"), false);
            case "estimate" -> new Field("예상 의료비", v.get("estimate"), false);
            case "net" -> new Field("실제 부담 (예상)", v.get("net"), false);
            case "grade" -> new Field("장기요양 등급", v.get("grade"), false);
            case "conditions" -> new Field("지병", v.get("conditions"), false);
            default -> throw new IllegalStateException("모르는 칸: " + key);
        };
    }

    static String fill(String template, Map<String, String> v) {
        return template.replace("{type}", v.get("type"))
                .replace("{admitted}", "입원".equals(v.get("admitted")) ? "입원" : "통원")
                .replace("{estimate}", Objects.requireNonNullElse(v.get("estimate"), "계산 중인 금액"))
                .replace("{net}", Objects.requireNonNullElse(v.get("net"), "계산 중인 금액"))
                .replace("{discharge}", Objects.requireNonNullElse(v.get("dischargeText"), "곧"))
                .replace("{grade}", v.get("grade"));
    }

    static String man(long won) { return won % 10000 == 0 ? (won / 10000) + "만원" : String.format("%,d원", won); }

    @SuppressWarnings("unchecked")
    private static List<Template> load() {
        try (InputStream in = AdminForms.class.getResourceAsStream("/rules/forms.yml")) {
            List<Map<String, Object>> list = new Yaml().load(in);
            List<Template> out = new ArrayList<>();
            for (Map<String, Object> m : list)
                out.add(new Template((String) m.get("id"), (String) m.get("title"), (String) m.get("office"), (String) m.get("how"),
                        (String) m.get("deadline"), (List<String>) m.getOrDefault("needs", List.of()), (List<String>) m.get("fields"),
                        (List<String>) m.get("attachments"), (String) m.get("reason")));
            return List.copyOf(out);
        } catch (java.io.IOException | RuntimeException e) {
            throw new IllegalStateException("신청서 규칙표(rules/forms.yml)를 읽지 못함", e);
        }
    }
}
