package com.meonjeobom.incident;

import com.fasterxml.jackson.databind.JsonNode;
import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.GeoData;
import com.meonjeobom.incident.data.Welfare;
import com.meonjeobom.incident.engine.Tool.Result;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/**
 * 심리고립 비용 (계획서 표 8 ⑤ "고독사 예방을 위한 정부 바우처 및 사회활동 보조금 안내").
 *
 * 화면에는 '고독사·고립' 같은 겁주는 말을 쓰지 않는다. 하는 일로 부른다 (안부 전화·방문, 난방비, 바깥 활동).
 * 가족에게 질문 하나("기초생활수급 · 기초연금만 · 둘 다 아님 · 모름")로 제도마다 받을 수 있는지 가른다. 자격 최종 판단은 주민센터.
 * 금액은 복지로 상세 원문이 있을 때만 그대로 인용하고, 없으면 지어내지 않는다.
 * 구에서 하는 안부 서비스는 통합돌봄 서비스 자원에서 찾고, 원래 사업 이름은 출처 칩에만 남긴다.
 * 관제에는 비용 칸이 통째로 가려진다 (IncidentService.opsLanes).
 */
@Service
public class IsolationSupport {

    /** 가족 답: 기초생활수급(생계·의료·주거급여) · 기초연금만 · 둘 다 아님 · 모름 */
    public enum Income { BASIC, PENSION, NONE, UNKNOWN }
    public enum Verdict { CAN, CHECK, NO }

    public record Program(String id, String name, String what, String verdict, String verdictText, String amount, String where, String source) {}
    public record Local(String name, String org, String tel, String source) {}
    public record View(long incidentId, String income, String question, List<String> options, List<Program> programs, List<Local> local,
                       List<String> askAtOffice, String note) {}

    static final String QUESTION = "어머님이 기초생활수급이나 기초연금을 받으시나요?";
    static final List<String> OPTIONS = List.of("기초생활수급", "기초연금만", "둘 다 아니에요", "잘 몰라요");
    static final String NOTE = "자격은 주민센터가 최종 확인해요 · 시연: 실제 신청은 나가지 않아요";
    private static final String NO_AMOUNT = "금액은 복지로 원문 확인 중";

    /** service: 복지로 지급 방식이 현물·서비스라 금액이 없는 제도 */
    private record Rule(String id, String name, String what, String where, boolean service) {}
    private static final List<Rule> RULES = List.of(
            new Rule("WLF00003191", "노인맞춤돌봄", "생활지원사가 정기적으로 찾아오고 전화로 안부를 여쭤요", "주민센터", true),
            new Rule("WLF00001093", "응급안전안심서비스", "집 안 활동·화재 감지기로 위급할 때 119와 담당자에게 바로 연락돼요", "주민센터", true),
            new Rule("WLF00000072", "에너지바우처", "겨울 난방비·여름 냉방비를 바우처로 지원해요", "주민센터 · ☎ 1600-3190", false),
            new Rule("WLF00001155", "노인일자리·사회활동", "활동비를 받으며 바깥 활동하고 사람을 만나요", "☎ 1544-3388 · 주민센터", false));
    private static final String SERVICE = "돈이 아니라 서비스로 받아요 (복지로 지급 방식: 현물·서비스)";

    private final GeoData geo;
    @Autowired(required = false) private Welfare welfare;
    @Autowired private ObjectProvider<IncidentService> incidentsRef;

    public IsolationSupport(GeoData geo) { this.geo = geo; }

    // ---------- 판정 ----------

    static Verdict verdict(String id, Income in) {
        return switch (id) {
            // 만 65세 이상 + 기초생활수급·차상위·기초연금
            case "WLF00003191", "WLF00001093" -> in == Income.BASIC || in == Income.PENSION ? Verdict.CAN : in == Income.NONE ? Verdict.NO : Verdict.CHECK;
            // 생계·의료·주거·교육급여 수급 가구 (기초연금만으로는 아님)
            case "WLF00000072" -> in == Income.BASIC ? Verdict.CAN : in == Income.UNKNOWN ? Verdict.CHECK : Verdict.NO;
            // 공익활동은 기초연금 수급자. 생계급여를 받으시거나 기초연금이 없으면 다른 유형을 물어본다
            case "WLF00001155" -> in == Income.PENSION ? Verdict.CAN : Verdict.CHECK;
            default -> Verdict.CHECK;
        };
    }

    static String verdictText(String id, Verdict v, Income in) {
        if (v == Verdict.CAN) return "받을 수 있어요";
        if (v == Verdict.NO) return "대상이 아니에요";
        if (id.equals("WLF00001155") && in == Income.BASIC) return "확인 필요 · 생계급여를 받으시면 공익활동 말고 다른 유형을 물어봐요";
        if (id.equals("WLF00001155") && in == Income.NONE) return "확인 필요 · 공익활동은 어렵고 다른 유형은 가능해요";
        return "주민센터에서 확인";
    }

    // ---------- 비용 에이전트 도구 ----------

    /** 플레이북 도구 voucherGuide (심리고립 비용 칸) */
    public Result guide(Incident inc) {
        View v = view(inc);
        List<Finding> f = new ArrayList<>();
        for (Program p : v.programs())
            f.add(new Finding(p.name() + " · " + p.what() + " · " + p.verdictText() + (p.amount() == null ? "" : " · " + p.amount()), Source.of(p.source())));
        for (Local l : v.local())
            f.add(new Finding("동네 안부 서비스 · " + l.name() + " · " + l.org() + (l.tel() == null ? "" : " ☎ " + l.tel()), Source.of(l.source())));
        long can = v.programs().stream().filter(p -> p.verdict().equals("CAN")).count();
        String headline = v.income() == null
                ? "받을 수 있는 지원 " + v.programs().size() + "가지 · 질문 하나에 답하면 어머님 대상인지 가려 드려요"
                : can > 0 ? "어머님이 받을 수 있는 지원 " + can + "가지 · 주민센터 한 번에 같이 물어봐요"
                : "주민센터에서 확인할 지원 " + v.askAtOffice().size() + "가지를 정리했어요";
        return new Result(headline, f);
    }

    // ---------- 보기 · 답 ----------

    public View view(long incidentId) { return incidentsRef.getObject().update(incidentId, this::view); }

    View view(Incident inc) {
        if (inc.type() != IncidentType.ISOLATION) throw new CareException("심리고립 사고에서만 써요");
        String saved = inc.memoText("support:income");
        Income in = saved == null ? Income.UNKNOWN : Income.valueOf(saved);
        List<Program> programs = new ArrayList<>();
        for (Rule r : order()) {
            Verdict v = verdict(r.id(), in);
            programs.add(new Program(r.id(), r.name(), r.what(), v.name(), saved == null ? "답하면 가려 드려요" : verdictText(r.id(), v, in),
                    r.service() ? SERVICE : amount(r.id()), r.where(), source(r.id())));
        }
        // 답한 뒤에는 받을 수 있는 것 → 확인할 것 → 대상 아닌 것 순서
        if (saved != null) programs.sort(Comparator.comparingInt(p -> Verdict.valueOf(p.verdict()).ordinal()));
        List<String> ask = programs.stream().filter(p -> !p.verdict().equals("NO") && p.where().contains("주민센터")).map(Program::name).toList();
        return new View(inc.id, saved, QUESTION, OPTIONS, programs, local(inc), ask, NOTE);
    }

    /** 가족 답 → 저장하고 비용 칸을 다시 쓴다 */
    public View answer(long incidentId, long guardianId, String answer) {
        Income in = switch (answer == null ? "" : answer) {
            case "기초생활수급", "BASIC" -> Income.BASIC;
            case "기초연금만", "PENSION" -> Income.PENSION;
            case "둘 다 아니에요", "NONE" -> Income.NONE;
            case "잘 몰라요", "UNKNOWN" -> Income.UNKNOWN;
            default -> throw new CareException("답을 골라 주세요");
        };
        return incidentsRef.getObject().update(incidentId, inc -> {
            Guardian g = inc.guardian(guardianId).orElseThrow(() -> new CareException("이 가구의 자녀가 아님: " + guardianId));
            if (inc.type() != IncidentType.ISOLATION) throw new CareException("심리고립 사고에서만 써요");
            inc.memo("support:income", in.name());
            AgentLane old = inc.lane(AgentKind.COST);
            Result r = guide(inc);
            if (old != null) inc.lane(new AgentLane(old.agent(), old.label(), old.state(), r.headline(), r.findings()));
            inc.say(AgentKind.COST.name(), "지원 대상 다시 계산 · " + r.headline());
            return view(inc);
        });
    }

    /** 노인맞춤돌봄 신청하러 갈 때 주민센터에서 같이 물어볼 것 */
    public List<String> askAtOffice(Incident inc) {
        if (inc.type() != IncidentType.ISOLATION) return List.of();
        return view(inc).askAtOffice().stream().filter(n -> !n.equals("노인맞춤돌봄")).toList();
    }

    // ---------- 도움 ----------

    /** 겨울(11~3월)이면 난방비를 앞에 */
    private static List<Rule> order() {
        int m = LocalDate.now().getMonthValue();
        if (m >= 11 || m <= 3) {
            List<Rule> list = new ArrayList<>(RULES);
            Rule energy = list.remove(2);
            list.add(0, energy);
            return list;
        }
        return RULES;
    }

    /** 복지로 상세 원문의 지원 내용 첫 문장 (금액이 있을 때만). 없으면 지어내지 않는다 */
    private String amount(String id) {
        if (welfare == null) return NO_AMOUNT;
        return welfare.find(id).map(s -> {
            String c = s.content() == null ? "" : s.content().strip();
            if (c.isEmpty() || !c.matches("(?s).*\\d[\\d,]*\\s*(원|만원|만 원).*")) return NO_AMOUNT;
            for (String line : c.split("[\\n○·-]+")) {
                String t = line.strip();
                if (t.matches(".*\\d[\\d,]*\\s*(원|만원|만 원).*")) return "지원 내용 · " + (t.length() > 70 ? t.substring(0, 70) + "…" : t);
            }
            return NO_AMOUNT;
        }).orElse(NO_AMOUNT);
    }

    private String source(String id) {
        return welfare == null ? "보건복지부" : welfare.find(id).map(s -> "복지로 · 한국사회보장정보원 중앙부처복지서비스 · " + s.name() + " (" + s.id() + ")").orElse("보건복지부");
    }

    /** 같은 구의 안부 서비스. 겁주는 사업 이름은 하는 일로 바꿔 부르고, 원래 이름은 출처에만 */
    List<Local> local(Incident inc) {
        String gu = inc.senior.gu();
        if (gu == null) return List.of();
        List<Local> out = new ArrayList<>(), later = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode it : geo.file("care").path("items")) {
            if (!gu.equals(it.path("gu").asText())) continue;
            for (JsonNode s : it.path("services")) {
                String p = s.path("program").asText().strip();
                String friendly = friendly(p);
                if (friendly == null || !seen.add(friendly)) continue;
                String tel = it.path("tel").asText("");
                Local l = new Local(friendly, it.path("name").asText(), tel.isBlank() ? null : tel, geo.sourceOf("care") + " · " + p);
                (friendly.contains("로봇") ? later : out).add(l);
            }
        }
        out.addAll(later);
        return out.size() > 3 ? List.copyOf(out.subList(0, 3)) : List.copyOf(out);
    }

    static String friendly(String program) {
        String p = program.replace(" ", "");
        if (p.contains("맞춤돌봄") || p.contains("장애인") || p.contains("청년")) return null; // 맞춤돌봄은 위 제도에서 · 다른 대상은 빼고
        if (p.contains("로봇")) return "말벗 돌봄로봇";
        if (p.contains("음료") || p.contains("우유") || p.contains("요구르트")) return "건강음료 배달하며 안부 확인";
        if (p.contains("AI") && p.contains("안부")) return "AI 안부 전화";
        if (p.contains("스마트") && p.contains("안부")) return "스마트 기기로 안부 확인";
        if (p.contains("말벗")) return "말벗 서비스";
        if (p.contains("안부") || p.contains("고독사") || p.contains("고립")) return "안부 전화·방문";
        return null;
    }
}
