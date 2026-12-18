package com.meonjeobom.incident;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.CareService;
import com.meonjeobom.incident.Model.IncidentType;
import com.meonjeobom.incident.Model.Warning;
import com.meonjeobom.incident.calc.RedFlagRules;
import com.meonjeobom.incident.calc.RedFlagRules.Level;
import com.meonjeobom.incident.calc.RedFlagRules.Sign;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.incident.llm.Explainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 안부전화 에이전트. AI 안부전화가 끝나면 부모님이 하신 말을 읽고:
 * 1) Gemini 가 사투리·돌려 말한 증상을 '근거 구절과 함께' 뽑는다 (동의했을 때만, 숫자는 가림)
 * 2) 코드 규칙(RedFlagRules)이 근거를 확인하고 응급·진료 권함·살펴봄을 정한다
 * 3) 응급이면 사람이 누르기 전에 그 사고(급성통증·외상골절·안전실종)를 열고 경고를 단다 → 종합 에이전트가 플레이북대로 움직인다.
 *    인지장애·심리고립 신호는 '오늘 챙길 일'로 그 사고 대응을 연다 (계획서 5대 사고)
 *    진료 권함·살펴봄이면 가족 기록에 '살펴볼 점'을 남긴다
 * 키가 없거나 한도 초과여도 낱말 규칙만으로 끝까지 돈다. 119 신고는 사람이 한다.
 */
@Component
public class CallWatchAgent {
    private static final Logger log = LoggerFactory.getLogger(CallWatchAgent.class);
    public static final String VIA = "AI 안부전화";
    /** 계획서: 전화와 챗봇은 같은 대화 분석 엔진. 말벗 봄이 대화도 같은 판정을 거친다 */
    public static final String CHAT_VIA = "말벗 봄이 대화";

    /** type: 분별한 사고 종류 (IncidentType 이름, 없으면 null) */
    public record Heard(long seniorId, Level level, String title, List<Sign> signs, boolean aiHelped, Long incidentId, String type) {}

    private final IncidentService incidents;
    private final Profiles profiles;
    private final CareService care;
    private final Explainer explainer;
    private final ObjectMapper json;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private CognitiveTrend trend;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private PrecursorTrend precursor;

    public CallWatchAgent(IncidentService incidents, Profiles profiles, CareService care, Explainer explainer, ObjectMapper json) {
        this.incidents = incidents;
        this.profiles = profiles;
        this.care = care;
        this.explainer = explainer;
        this.json = json;
    }

    @EventListener
    public void onCall(CareService.CallHeardEvent e) {
        Runnable job = () -> {
            try { hear(e.seniorId(), e.parentSaid()); }
            catch (RuntimeException ex) { log.warn("안부전화 에이전트 실패 (통화 기록은 그대로): {}", ex.toString()); }
        };
        // Gemini 를 부를 땐 돌봄 잠금 밖에서 (최대 수십 초 관제·통화 처리가 멈추지 않게). 키가 없으면 바로 (규칙만, 빠름)
        if (explainer.available()) Thread.startVirtualThread(job); else job.run();
    }

    /** 부모님이 하신 말만 넣는다 (AI 질문이 섞이면 "토하신 적 있으세요?" 같은 말에 걸린다) */
    public Heard hear(long seniorId, String parentSaid) { return hear(seniorId, parentSaid, VIA); }

    @org.springframework.beans.factory.annotation.Autowired(required = false) @org.springframework.context.annotation.Lazy
    private com.meonjeobom.agent.CheckAgent checkAgent;

    /** 시연 통화 (관제 '부모님 말 넣기' · 시연 재생): 들은 말로 판단하고, 자녀 앱 통화 기록에도 남긴다 */
    public Heard hearDemoCall(long seniorId, String parentSaid) {
        Heard h = hear(seniorId, parentSaid);
        if (checkAgent != null) {
            String labels = h.signs() == null || h.signs().isEmpty() ? null : h.signs().stream().map(Sign::label).collect(Collectors.joining(" · "));
            String core = labels == null ? "시연 통화 · 특별한 위험 신호는 없었어요" : "시연 통화 · 위험 신호 " + h.signs().size() + "개 (" + labels + ")";
            List<String> follow = labels == null ? List.of("다음 안부전화에서 이어서 여쭤봐요")
                    : List.of(h.title() == null ? "가족에게 바로 알렸어요" : h.title() + " → 가족에게 바로 알렸어요", "진단이 아니라 경고예요");
            checkAgent.recordDemo(seniorId, parentSaid, core, follow);
        }
        return h;
    }

    /** 말벗 봄이 대화에서 부모님이 쓴 말 */
    public Heard hearChat(long seniorId, String parentSaid) { return hear(seniorId, parentSaid, CHAT_VIA); }

    Heard hear(long seniorId, String parentSaid, String via) {
        String said = parentSaid == null ? "" : parentSaid.trim();
        List<Sign> ai = canAsk(seniorId) ? extract(said) : List.of();
        RedFlagRules.Result r = RedFlagRules.judge(said, ai);
        // 통증 전조(수면 문제·두통 등)도 날짜별로 (계획서 표 8 ② 예방). 응급이면 사고가 열리므로 그 밖일 때 알림
        if (precursor != null) {
            List<String> pre = r.signs().stream().map(Sign::code).filter(PrecursorTrend.CODES::contains).toList();
            if (!pre.isEmpty()) {
                if (r.opens()) pre.forEach(c -> precursor.record(seniorId, c, via, LocalDateTime.now()));
                else precursor.heard(seniorId, pre, via);
            }
        }
        // 인지 신호는 날짜별로 모은다 (계획서 표 8 ① 예방: 대화 패턴)
        List<String> cog = r.signs().stream().map(Sign::code).filter(CognitiveTrend.CODES::contains).toList();
        if (trend != null && !cog.isEmpty()) {
            trend.record(seniorId, cog, via);
            // 초조·흥분 한 번은 '살펴봄'이지만, 7일 안에 2일째면 패턴으로 보고 인지장애 대응을 연다
            int days = trend.daysWith(seniorId, CognitiveTrend.CODES);
            if (!r.opens() && cog.contains("AGITATED") && days >= 2) {
                Warning w = new Warning("URGENT", "며칠째 반복되는 초조 신호", r.signs().stream().map(Sign::label).toList(),
                        r.signs().stream().map(Sign::quote).toList(), "갑자기 심해졌으면 섬망부터(오늘 진료) · 서서히 늘면 치매안심센터 검진",
                        RedFlagRules.NOTE, "대화 패턴 규칙 · 최근 7일 중 " + days + "일 인지 신호 (코드가 셈)", via, LocalDateTime.now(), List.copyOf(r.aiSigns()));
                long id = incidents.openFromCall(seniorId, IncidentType.COGNITIVE, w, via + "에서 며칠째 반복되는 초조 신호를 들었어요");
                return new Heard(seniorId, Level.URGENT, w.title(), r.signs(), !r.aiSigns().isEmpty(), id, "COGNITIVE");
            }
        }
        Long incidentId = null;
        if (r.opens()) {
            Warning w = new Warning(r.level().name(), r.title(), r.signs().stream().map(Sign::label).toList(),
                    r.signs().stream().map(Sign::quote).toList(), r.action(), r.note(), r.source(), via, LocalDateTime.now(),
                    List.copyOf(r.aiSigns()));
            incidentId = incidents.openFromCall(seniorId, IncidentType.valueOf(r.type()), w, sentence(r, via));
        } else if (r.level() != Level.NONE) {
            try { care.note(seniorId, "안부전화 에이전트", "살펴볼 점 · " + labels(r) + " → " + r.action()); }
            catch (RuntimeException ignored) { /* 등록 안 된 가구 */ }
        }
        return new Heard(seniorId, r.level(), r.title(), r.signs(), !r.aiSigns().isEmpty(), incidentId, r.type());
    }

    /** 평가용: 사고를 열지 않고 판정만 (AI 보탬 포함 여부를 함께 돌려줌) */
    public RedFlagRules.Result assess(long seniorId, String said, boolean useAi) {
        List<Sign> ai = useAi && canAsk(seniorId) ? extract(said == null ? "" : said) : List.of();
        return RedFlagRules.judge(said, ai);
    }

    public record EvalRow(String group, String text, String expected, String rules, String withAi, List<String> aiSigns) {}
    public record EvalGroup(String group, int total, int rulesOk, int withAiOk) {}
    public record Eval(boolean aiUsed, List<EvalGroup> groups, List<EvalRow> rows) {}

    /**
     * resources/eval/redflag_eval.json 문장들을 규칙만 / 규칙+AI 로 돌려 맞힌 수를 센다 (사고는 열지 않음).
     * 평가 문장은 팀이 지어낸 문장이라 부모님 동의와 상관없이 Gemini 키만 있으면 AI 쪽도 돌린다.
     */
    public Eval evaluate(long seniorId) {
        JsonNode items;
        try (var in = CallWatchAgent.class.getResourceAsStream("/eval/redflag_eval.json")) { items = json.readTree(in).path("items"); }
        catch (Exception e) { throw new IllegalStateException(e); }
        boolean ai = explainer.available();
        List<EvalRow> rows = new ArrayList<>();
        for (JsonNode it : items) {
            String text = it.path("text").asText();
            boolean typed = it.has("type") || it.path("group").asText().equals("five"); // 5대 사고: 등급과 사고 종류가 둘 다 맞아야
            String exp = it.path("expected").asText() + (typed && it.hasNonNull("type") ? "·" + it.get("type").asText() : "");
            var r1 = RedFlagRules.judge(text);
            var r2 = ai ? RedFlagRules.judge(text, extract(text)) : r1;
            rows.add(new EvalRow(it.path("group").asText(), text, exp, label(r1, typed), label(r2, typed), List.copyOf(r2.aiSigns())));
        }
        List<EvalGroup> groups = rows.stream().map(EvalRow::group).distinct().map(g -> new EvalGroup(g,
                (int) rows.stream().filter(r -> r.group().equals(g)).count(),
                (int) rows.stream().filter(r -> r.group().equals(g) && r.rules().equals(r.expected())).count(),
                (int) rows.stream().filter(r -> r.group().equals(g) && r.withAi().equals(r.expected())).count())).toList();
        return new Eval(ai, groups, rows);
    }

    private static String label(RedFlagRules.Result r, boolean typed) {
        return r.level().name() + (typed && r.type() != null && r.level() != Level.NONE && r.level() != Level.WATCH ? "·" + r.type() : "");
    }

    /** 가족에게 보이는 한 줄. 숫자가 없는 템플릿이라 키가 없어도 같다 */
    static String sentence(RedFlagRules.Result r) { return sentence(r, VIA); }

    static String sentence(RedFlagRules.Result r, String via) {
        String lead = switch (r.type() == null ? "" : r.type()) {
            case "MISSING" -> "라서 지금 계신 곳부터 확인하도록 가족에게 알렸어요. 못 찾으면 112예요. ";
            case "COGNITIVE" -> "라서 가족에게 알리고 치매안심센터 검진을 이어서 준비해요. ";
            case "ISOLATION" -> "라서 가족에게 오늘 꼭 연락드리도록 알렸어요. ";
            case "FRACTURE" -> "라서 119를 먼저 안내하고 가족에게 알렸어요. 억지로 일으키지 않게 해 주세요. ";
            default -> "라서 119를 먼저 안내하고 가족에게 알렸어요. 응급실 정보는 가족이 이어서 확인해요. ";
        };
        return (CHAT_VIA.equals(via) ? "대화에서" : "통화에서") + " 들은 말: " + labels(r) + ". " + r.title() + lead + r.note() + ".";
    }

    private static String labels(RedFlagRules.Result r) { return r.signs().stream().map(Sign::label).collect(Collectors.joining("·")); }

    private boolean canAsk(long seniorId) {
        try { return explainer.available() && profiles.consent(seniorId).callSummary(); }
        catch (RuntimeException e) { return false; }
    }

    /** Gemini: 목록에 있는 증상만, 부모님 말에서 그대로 복사한 근거 구절과 함께. 판정은 하지 않는다 */
    List<Sign> extract(String said) {
        if (said.isBlank()) return List.of();
        String masked = said.replaceAll("\\d", "#"); // 전화번호·주소 숫자는 보내지 않는다
        StringBuilder vocab = new StringBuilder();
        RedFlagRules.labels().forEach((code, label) -> vocab.append("- ").append(code).append(": ").append(label).append('\n'));
        String prompt = """
                너는 혼자 사시는 어르신과의 안부전화에서 어르신이 한 말을 읽는다.
                아래 목록에 있는 증상만 찾아라 (몸 증상뿐 아니라 넘어짐·길 잃음·기억 혼동·외로움 같은 상황 단서도 목록에 있다). 사투리·돌려 말한 표현도 찾되, 아니라고 말한 것("안 토했어", "어지럽진 않아")은 빼라.
                진단하거나 병명을 말하지 마라. 근거(quote)는 어르신 말에서 글자 그대로 복사한 짧은 구절이어야 한다.
                목록:
                %s
                어르신이 한 말:
                %s
                JSON만: {"signs":[{"code":"목록의 코드","quote":"그대로 복사한 구절"}]}
                """.formatted(vocab, masked);
        try {
            String out = explainer.askJson(prompt);
            if (out == null) return List.of();
            JsonNode n = json.readTree(out).path("signs");
            List<Sign> list = new ArrayList<>();
            for (JsonNode s : n) list.add(new Sign(s.path("code").asText(), null, s.path("quote").asText()));
            return list;
        } catch (Exception e) {
            return List.of();
        }
    }
}
