package com.meonjeobom.incident;

import com.meonjeobom.account.Senior;
import com.meonjeobom.account.SeniorRepo;
import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.data.GeoData;
import com.meonjeobom.incident.data.GeoData.Place;
import com.meonjeobom.incident.engine.Tool.Result;
import com.meonjeobom.incident.tool.ToolBox;
import com.meonjeobom.push.Notifier;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.*;

/**
 * 심리고립 행정 (계획서 표 8 ⑤ "지자체 노인 맞춤 돌봄 서비스 및 생활지원사 방문 자동신청").
 *
 * 노인맞춤돌봄은 주민센터 방문 신청이고 기관 전자접수 API가 없어서, 서버가 대신 접수하지는 않는다 (시연: 실제 신청은 안 나감).
 * 대신 행정 에이전트가 신청 준비를 전부 해 둔다: 대상 기준 · 가장 가까운 주민센터 · 구 담당 기관 · 채운 신청서.
 * 가족은 누가 갈지만 누른다. 그 뒤 신청 → 방문 조사 → 선정(30일 안) → 생활지원사 첫 방문을 단계로 따라간다.
 * 생활지원사는 따로 신청하지 않는다: 선정되면 담당 기관이 배정해 보낸다. 첫 방문 날짜가 잡히면 봄이가 어머님께 미리 알린다.
 *
 * 상태는 사고 메모(cc:*)에 둬서 서버를 다시 켜도 남는다. 관제에는 단계만 가고 주민센터·날짜·사람 이름은 가족에게만.
 */
@Service
public class CustomCare {

    public static final String FORM = "SENIOR_CUSTOM_CARE";
    /** 중재 에이전트 역할 카드: 이 역할을 맡은(또는 제안받은) 사람이 노인맞춤돌봄 신청 · 복지관 물어보기의 기본 담당 */
    public static final String OFFICE_ROLE = "주민센터·복지관 담당";

    /** 역할 카드 담당: 맡았으면 그 사람(accepted), 아니면 제안받은 사람 */
    public record Owner(Long id, String name, boolean accepted) {}

    public static Owner owner(Incident inc) {
        for (RoleCard r : inc.roles()) {
            if (!OFFICE_ROLE.equals(r.title())) continue;
            if (r.assignee() != null) return new Owner(r.assignee(), r.assigneeName(), true);
            if (r.suggested() != null) return new Owner(r.suggested(), r.suggestedName(), false);
        }
        return null;
    }

    /** 지나온 단계 수 = ordinal (USING 은 이미 이용 중이라 단계 없음) */
    public enum Stage { PREP, APPLYING, SENT, SURVEY, SELECTED, VISIT, USING }

    public record Step(String title, String detail, String state) {}
    public record View(long incidentId, String stage, boolean using, List<String> eligibility,
                       String office, Double officeKm, String officeTel, String provider, String providerTel,
                       Long assignee, String assigneeName, String applyDate, String visitDate, List<Step> steps, List<String> askAlso, String note,
                       Owner owner) {}

    static final List<String> ELIGIBILITY = List.of(
            "만 65세 이상",
            "기초생활수급 · 차상위 · 기초연금 수급 중 하나",
            "혼자 생활하기 어려워 돌봄이 필요한 분 (주민센터 방문 조사로 판단)");
    private static final String NOTE = "시연: 실제 신청은 나가지 않아요 · 자격은 주민센터가 확인해요";

    private final GeoData geo;
    @Autowired private ObjectProvider<IncidentService> incidentsRef;
    @Autowired private ObjectProvider<ToolBox> toolsRef;
    @Autowired(required = false) private SeniorRepo seniors;
    @Autowired(required = false) private Notifier notifier;
    @Autowired(required = false) private IsolationSupport support;

    public CustomCare(GeoData geo) { this.geo = geo; }

    // ---------- 행정 에이전트 도구 ----------

    /** 플레이북 도구 customCare: 대상 기준 · 주민센터 · 담당 기관을 찾고 신청 준비를 끝낸다 */
    public Result prepare(Incident inc) {
        if (inc.type() != IncidentType.ISOLATION) return Result.none();
        Place office = office(inc);
        Place provider = provider(inc);
        if (office != null) {
            inc.memo("cc:office", office.name());
            inc.memo("cc:officeKm", String.valueOf(office.km()));
            if (office.tel() != null && !office.tel().isBlank()) inc.memo("cc:officeTel", office.tel());
        }
        if (provider != null) {
            inc.memo("cc:provider", provider.name());
            if (provider.tel() != null && !provider.tel().isBlank()) inc.memo("cc:providerTel", provider.tel());
        }
        Source welfare = Source.of("복지로 · 한국사회보장정보원 중앙부처복지서비스 · 노인맞춤돌봄서비스 (WLF00003191)");
        Source care = Source.of(geo.sourceOf("care"));
        String officeName = office == null ? "사시는 곳 주민센터" : office.name();
        String providerLine = provider == null ? inc.senior.gu() + " 노인맞춤돌봄 담당 기관은 주민센터에서 알려 줘요"
                : inc.senior.gu() + " 노인맞춤돌봄 담당 · " + provider.name() + (provider.tel() == null || provider.tel().isBlank() ? "" : " ☎ " + provider.tel());
        List<Finding> f = new ArrayList<>();
        if (using(inc)) {
            inc.memo("cc:stage", Stage.USING.name());
            f.add(new Finding("이미 노인맞춤돌봄을 받고 계세요 · 담당 생활지원사에게 이번 일을 알리고 방문·전화 안부를 늘려 달라고 요청해요", welfare));
            f.add(new Finding(providerLine, provider == null ? welfare : care));
            return new Result("노인맞춤돌봄 이용 중 · 생활지원사 안부를 늘려 달라고 요청해요", f);
        }
        if (inc.memoText("cc:stage") == null) inc.memo("cc:stage", Stage.PREP.name());
        f.add(new Finding("노인맞춤돌봄 대상 · " + String.join(" · ", ELIGIBILITY), welfare));
        f.add(new Finding("신청 · " + officeName + (office == null ? "" : " " + office.km() + "km") + " · 가족이 대신 방문 신청 가능 · 신청서는 채워 뒀어요 (신분증 지참)",
                office == null ? welfare : Source.of(geo.sourceOf("shelter"))));
        f.add(new Finding("생활지원사 · 선정되면 담당 기관이 배정해 집으로 찾아오고 전화로 안부를 여쭤요 · " + providerLine, provider == null ? welfare : care));
        return new Result("노인맞춤돌봄 신청 준비 끝 · 누가 " + officeName + "에 갈지만 정하면 돼요", f);
    }

    private boolean using(Incident inc) {
        if (seniors == null) return false;
        return seniors.findById(inc.senior.id()).map(Senior::getCareService).map(u -> u == Senior.Using.CUSTOM_CARE).orElse(false);
    }

    /** 가장 가까운 주민센터·행정복지센터 (연락 사다리와 같은 목록) */
    private Place office(Incident inc) {
        return geo.nearestOffice(inc.senior.lat(), inc.senior.lng());
    }

    /** 같은 구에서 노인맞춤돌봄 프로그램을 하는 기관 (통합돌봄 서비스 자원) */
    private Place provider(Incident inc) {
        String gu = inc.senior.gu();
        if (gu == null) return null;
        for (JsonNode it : geo.file("care").path("items")) {
            if (!gu.equals(it.path("gu").asText())) continue;
            for (JsonNode s : it.path("services")) {
                String p = s.path("program").asText().replace(" ", "");
                if (p.contains("노인맞춤돌봄")) {
                    return new Place(null, it.path("name").asText(), gu, it.path("addr").asText(null), it.path("tel").asText(null),
                            null, null, 0, it);
                }
            }
        }
        return null;
    }

    // ---------- 보기 ----------

    public View view(long incidentId) {
        IncidentService incidents = incidentsRef.getObject();
        return incidents.update(incidentId, this::view);
    }

    View view(Incident inc) {
        String st = inc.memoText("cc:stage");
        if (st == null) return new View(inc.id, null, false, ELIGIBILITY, null, null, null, null, null, null, null, null, null, List.of(), List.of(), NOTE, owner(inc));
        Stage s = Stage.valueOf(st);
        Long by = longOf(inc.memoText("cc:by"));
        String office = inc.memoText("cc:office"), provider = inc.memoText("cc:provider");
        String apply = inc.memoText("cc:applyDate"), visit = inc.memoText("cc:visitDate");
        List<Step> steps = new ArrayList<>();
        if (s != Stage.USING) {
            String[][] rows = {
                    {"신청 준비", "대상 기준 · 주민센터 · 신청서를 행정 에이전트가 챙겼어요"},
                    {"주민센터 신청", by == null ? "누가 갈지 정해요" : inc.nameOf(by) + " · " + day(apply) + " " + (office == null ? "주민센터" : office)},
                    {"방문 조사", "담당자가 집에 찾아와 생활 모습을 여쭤봐요"},
                    {"선정", "신청 뒤 30일 안에 결정 · 담당 기관이 생활지원사를 배정해요"},
                    {"생활지원사 첫 방문", visit == null ? "선정되면 날짜가 잡혀요" : day(visit) + " · 그 뒤로 정기적으로 찾아오고 전화로 안부를 여쭤요"}};
            for (int i = 0; i < rows.length; i++)
                steps.add(new Step(rows[i][0], rows[i][1], i < s.ordinal() ? "DONE" : i == s.ordinal() ? "NOW" : "NEXT"));
        }
        String kmText = inc.memoText("cc:officeKm");
        return new View(inc.id, s.name(), s == Stage.USING, ELIGIBILITY, office, kmText == null ? null : Double.valueOf(kmText),
                inc.memoText("cc:officeTel"), provider, inc.memoText("cc:providerTel"),
                by, by == null ? null : inc.nameOf(by), apply, visit, steps, askAlso(inc), NOTE, owner(inc));
    }

    // ---------- 가족 ----------

    /** "이걸로 신청": 누가 주민센터에 갈지 정한다 (날짜는 다음 평일). 마감에 올라간다 */
    public View apply(long incidentId, long guardianId, Long assigneeId) {
        IncidentService incidents = incidentsRef.getObject();
        View v = incidents.update(incidentId, inc -> {
            Guardian me = member(inc, guardianId);
            Guardian who = assigneeId == null ? me : member(inc, assigneeId);
            Stage s = stage(inc);
            if (s == Stage.USING) throw new CareException("이미 노인맞춤돌봄을 이용 중이세요");
            if (s.ordinal() > Stage.APPLYING.ordinal()) throw new CareException("이미 신청했어요");
            LocalDate date = nextWeekday(LocalDate.now());
            inc.memo("cc:stage", Stage.APPLYING.name());
            inc.memo("cc:by", String.valueOf(who.id()));
            inc.memo("cc:applyDate", date.toString());
            String office = Optional.ofNullable(inc.memoText("cc:office")).orElse("주민센터");
            inc.say(me.name(), "맞춤돌봄 · " + (who.id() == me.id() ? "제가" : who.name() + " 님이") + " " + day(date.toString()) + " " + office + "에 신청하러 가요");
            List<String> also = askAlso(inc);
            inc.say(AgentKind.ADMIN.name(), "노인맞춤돌봄 진행 1/4 · 신청서와 준비물(신분증)을 신청하러 갈 가족에게 보냈어요"
                    + (also.isEmpty() ? "" : " · 같이 물어볼 지원 " + also.size() + "가지"));
            deadlines(inc);
            return view(inc);
        });
        push(incidentId, "노인맞춤돌봄 신청", v.assigneeName() + " 님이 " + day(v.applyDate()) + " " + Optional.ofNullable(v.office()).orElse("주민센터") + "에 신청하러 가요");
        return v;
    }

    /** 맡은 사람이 "신청했어요" → 신청서도 낸 것으로 */
    public View applied(long incidentId, long guardianId) {
        IncidentService incidents = incidentsRef.getObject();
        return incidents.update(incidentId, inc -> {
            Guardian me = member(inc, guardianId);
            if (stage(inc) != Stage.APPLYING) throw new CareException("신청하러 갈 사람을 먼저 정해요");
            inc.memo("cc:stage", Stage.SENT.name());
            inc.memo("cc:sentAt", LocalDate.now().toString());
            try { AdminForms.submit(inc, FORM, me.name()); } catch (CareException ignored) { /* 신청서가 없는 사고 */ }
            inc.say(me.name(), "맞춤돌봄 · 주민센터에 신청했어요");
            inc.say(AgentKind.ADMIN.name(), "노인맞춤돌봄 진행 2/4 · 신청 접수 · 다음은 방문 조사 (결정은 30일 안)");
            deadlines(inc);
            return view(inc);
        });
    }

    // ---------- 시연: 다음 단계 ----------

    /** 관제 시연 버튼: 가장 최근 심리고립 사고를 한 단계 넘긴다 (조사 → 선정 → 첫 방문은 실제로는 기관이 알려 줌) */
    public View demoNext() {
        IncidentService incidents = incidentsRef.getObject();
        IncidentView latest = incidents.all().stream()
                .filter(x -> "ISOLATION".equals(x.type()) && !"CLOSED".equals(x.stage())).findFirst()
                .orElseThrow(() -> new CareException("진행 중인 심리고립 사고가 없어요"));
        long id = latest.incidentId();
        Stage s = incidents.update(id, CustomCare::stageOrNull);
        if (s == null) throw new CareException("행정 에이전트가 아직 준비 전이에요 (연락 사다리를 먼저 끝내요)");
        if (latest.family().isEmpty()) throw new CareException("가족이 없어요");
        long first = latest.family().get(0).id();
        return switch (s) {
            case PREP -> {
                CustomCare.Owner o = incidents.update(id, CustomCare::owner);
                yield apply(id, first, o == null ? null : o.id());
            }
            case APPLYING -> {
                Long by = incidents.update(id, inc -> longOf(inc.memoText("cc:by")));
                yield applied(id, by == null ? first : by);
            }
            case SENT -> advance(id, Stage.SURVEY, "노인맞춤돌봄 진행 3/4 · 방문 조사를 마쳤어요 · 결정을 기다려요", null);
            case SURVEY -> {
                LocalDate visit = nextWeekday(LocalDate.now().plusDays(2));
                View v = advance(id, Stage.SELECTED, "노인맞춤돌봄 진행 4/4 · 선정됐어요 · 생활지원사가 배정됐어요", visit);
                push(id, "노인맞춤돌봄 선정", "생활지원사 첫 방문 " + day(visit.toString()) + " · 봄이가 어머님께도 미리 알려 드려요");
                yield v;
            }
            case SELECTED -> advance(id, Stage.VISIT, "노인맞춤돌봄 · 생활지원사 첫 방문을 마쳤어요 · 이제 정기적으로 찾아와요", null);
            case VISIT, USING -> incidents.update(id, this::view);
        };
    }

    private View advance(long id, Stage to, String say, LocalDate visit) {
        return incidentsRef.getObject().update(id, inc -> {
            inc.memo("cc:stage", to.name());
            if (visit != null) inc.memo("cc:visitDate", visit.toString());
            inc.say(AgentKind.ADMIN.name(), say);
            deadlines(inc);
            return view(inc);
        });
    }

    // ---------- 봄이 ----------

    /** 첫 방문 날짜가 잡히면 봄이가 어머님께 한 번 알린다. 알릴 게 없으면 null */
    public String parentNotice(long seniorId) {
        IncidentService incidents = incidentsRef.getObject();
        Optional<Incident> open = incidents.openOf(seniorId);
        if (open.isEmpty() || open.get().type() != IncidentType.ISOLATION) return null;
        return incidents.update(open.get().id, inc -> {
            Stage s = stageOrNull(inc);
            String visit = inc.memoText("cc:visitDate");
            if (s == null || s.ordinal() < Stage.SELECTED.ordinal() || s == Stage.USING || visit == null || inc.memoText("cc:told") != null) return null;
            inc.memo("cc:told", LocalDate.now().toString());
            return day(visit) + "에 생활지원사 선생님이 처음 찾아오세요. " + inc.senior.gu() + "에서 연결해 드린 분이에요. "
                    + "문 열어 드리기 전에 신분증을 보여 달라고 하셔도 돼요.";
        });
    }

    // ---------- 도움 ----------

    /** 주민센터에 간 김에 같이 물어볼 지원 (비용 에이전트가 고른 것) */
    private List<String> askAlso(Incident inc) { return support == null ? List.of() : support.askAtOffice(inc); }

    private void deadlines(Incident inc) {
        ToolBox tools = toolsRef.getIfAvailable();
        if (tools != null) tools.all().get("makeDeadlines").run(inc);
    }

    private void push(long incidentId, String title, String body) {
        if (notifier == null) return;
        try {
            IncidentView v = incidentsRef.getObject().view(incidentId);
            notifier.direct(v.family().stream().map(Guardian::id).toList(), v.seniorName() + " · " + title, body, "custom-care-" + incidentId,
                    Map.of("incidentId", String.valueOf(incidentId)));
        } catch (RuntimeException ignored) { /* 알림 실패는 흐름을 막지 않는다 */ }
    }

    static Stage stageOrNull(Incident inc) {
        String st = inc.memoText("cc:stage");
        return st == null ? null : Stage.valueOf(st);
    }

    private static Stage stage(Incident inc) {
        Stage s = stageOrNull(inc);
        if (s == null) throw new CareException("행정 에이전트가 아직 준비 전이에요");
        return s;
    }

    private static Guardian member(Incident inc, long id) {
        return inc.guardian(id).orElseThrow(() -> new CareException("이 가구의 자녀가 아님: " + id));
    }

    static LocalDate nextWeekday(LocalDate from) {
        LocalDate d = from.plusDays(1);
        while (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) d = d.plusDays(1);
        return d;
    }

    /** "12월 18일 (금)" */
    static String day(String iso) {
        if (iso == null) return "";
        LocalDate d = LocalDate.parse(iso);
        return d.getMonthValue() + "월 " + d.getDayOfMonth() + "일 (" + d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")";
    }

    private static Long longOf(String s) { return s == null ? null : Long.valueOf(s); }
}
