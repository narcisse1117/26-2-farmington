package com.meonjeobom.incident;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.GeoData;
import com.meonjeobom.incident.engine.Tool.Result;
import com.meonjeobom.incident.tool.ToolBox;
import com.meonjeobom.push.Notifier;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/**
 * 심리고립 치료·회복 (계획서 표 8 ⑤ "지역 노인복지관의 사회적 관계망 형성 프로그램 맞춤 매칭").
 *
 * 자녀가 짐작해서 고르지 않고 말벗 봄이가 어머님께 직접 여쭤본다:
 *   봄이 "요즘 뭐 하실 때 제일 즐거우세요?" → 답에 맞는 가까운 복지관 하나를 "알아봐 드릴까요?" → 어머님 "좋아요"
 *   → 자녀에게 카드 (한 명이 복지관에 물어보기) → 자녀가 프로그램·시간을 적으면 첫 방문 같이 가기 마감 → 봄이가 어머님께 다시 알려 드림.
 * 복지관별 프로그램 공개 데이터가 없어서 "있는지 알아봐 드릴까요?"로만 말한다 (있다고 단정하지 않음).
 * 고립·고독·외로움 같은 낱말은 어머님 화면에도 자녀 화면에도 쓰지 않는다.
 * 자녀에게 가는 건 어머님이 "좋아요"를 누른 결과뿐이다 (대화 내용은 보내지 않음). 관제에는 "복지관 연결 진행 n/3"만.
 * 상태는 사고 메모(sm:*)에 둔다.
 */
@Service
public class SocialMatch {

    /** ASKED 질문함 · OFFERED 봄이가 권함 · LATER 다음에요 · WANTS 어머님 좋아요 · ASKING 자녀가 물어보는 중 · FOUND 프로그램 확인 · JOINED 첫 방문 */
    public enum Stage { ASKED, OFFERED, LATER, WANTS, ASKING, FOUND, JOINED }

    /** 봄이 질문 버튼 → 복지관 프로그램 유형 (data-tools/build_social.py KINDS) · 권할 때 이름 */
    record Like(String button, String kind, String label, String nice) {}
    static final List<Like> LIKES = List.of(
            new Like("노래 부르기", "노래·체조", "노래 교실", "노래 부르시면 기분이 좋아지시죠."),
            new Like("사람들이랑 이야기", "동네모임", "이야기 나누는 모임", "이야기 나누다 보면 시간 가는 줄 모르시죠."),
            new Like("산책·체조", "노래·체조", "건강 체조 교실", "몸을 움직이시면 개운하시죠."),
            new Like("새로 배우기", "스마트폰·배움", "스마트폰 교실", "새로 배우시는 거 멋져요."),
            new Like("잘 모르겠어요", null, "또래분들 모임", "그러실 수 있지요."));
    static final String QUESTION = "요즘 뭐 하실 때 제일 즐거우세요?";
    static final List<String> YES_NO = List.of("좋아요", "다음에요");
    static final int MAX_KM = 3;

    public record Place(String name, String kind, String addr, String tel, double km, List<String> kinds, List<String> programs) {}
    public record Step(String title, String detail, String state) {}
    public record View(long incidentId, String stage, String like, String label, Place place, List<Place> nearby,
                       Long assignee, String assigneeName, String program, String callScript, List<Step> steps, String note,
                       CustomCare.Owner owner) {}
    public record Reply(String text, List<String> quick) {}

    private static final String NOTE = "복지관 프로그램은 공개 데이터가 없어 전화로 확인해요 · 봄이는 '있는지 알아봐 드릴까요'로만 여쭤요";

    private final GeoData geo;
    @Autowired private ObjectProvider<IncidentService> incidentsRef;
    @Autowired private ObjectProvider<ToolBox> toolsRef;
    @Autowired(required = false) private Notifier notifier;

    public SocialMatch(GeoData geo) { this.geo = geo; }

    // ---------- 치료·회복 에이전트 도구 ----------

    /** 플레이북 도구 socialMatch: 가까운 복지관·경로당을 찾고 봄이가 여쭤볼 준비를 한다 */
    public Result prepare(Incident inc) {
        if (inc.type() != IncidentType.ISOLATION) return Result.none();
        List<Place> near = nearby(inc);
        if (near.isEmpty()) return Result.of("가까운 복지관은 주민센터에서 함께 찾아요");
        inc.memo("sm:ready", "1");
        Source src = Source.of(geo.sourceOf("social"));
        List<Finding> f = new ArrayList<>();
        for (Place p : near)
            f.add(new Finding((p.kind().equals("경로당") ? "경로당 · " : "복지관 · ") + p.name() + " " + p.km() + "km"
                    + (p.tel() == null || p.tel().isBlank() ? "" : " ☎ " + p.tel())
                    + (p.programs().isEmpty() ? " · 프로그램은 전화로 확인" : " · " + String.join(", ", p.programs().subList(0, Math.min(2, p.programs().size())))), src));
        f.add(new Finding("말벗 봄이가 다음 대화에서 어머님께 좋아하시는 걸 여쭤보고, 맞는 곳을 권해 드려요", Source.of("말벗 봄이")));
        return new Result("가까운 복지관 · 경로당 " + near.size() + "곳 · 봄이가 어머님께 좋아하시는 걸 여쭤볼게요", f);
    }

    /** 집에서 가까운 복지관 2곳 + 경로당 1곳 */
    List<Place> nearby(Incident inc) {
        List<Place> out = new ArrayList<>(halls(inc, null).stream().limit(2).toList());
        center(inc).ifPresent(out::add);
        return out;
    }

    /** 가까운 복지관 (3km 안). kind 가 있으면 그 유형 프로그램이 알려진 곳을 먼저 */
    List<Place> halls(Incident inc, String kind) {
        Double lat = inc.senior.lat(), lng = inc.senior.lng();
        if (lat == null || lng == null) return List.of();
        List<Place> all = new ArrayList<>();
        for (JsonNode it : geo.file("social").path("items")) {
            if (!it.hasNonNull("lat")) continue;
            double km = Math.round(GeoData.km(lat, lng, it.get("lat").asDouble(), it.get("lng").asDouble()) * 10) / 10.0;
            if (km > MAX_KM) continue;
            all.add(new Place(it.path("name").asText(), "복지관", it.path("addr").asText(null), it.path("tel").asText(null), km,
                    texts(it.path("kinds")), texts(it.path("programs"))));
        }
        // 전화로 물어봐야 하니 번호가 없는 곳은 뒤로 (1km 벌점) · 어르신 전용인 노인복지관을 종합사회복지관보다 앞으로 (0.3km)
        Comparator<Place> by = Comparator.comparingDouble(p -> p.km() + (p.tel() == null || p.tel().isBlank() ? 1 : 0) + (p.name().contains("노인") ? 0 : 0.3));
        if (kind != null) by = Comparator.<Place>comparingInt(p -> p.kinds().contains(kind) ? 0 : 1).thenComparing(by);
        all.sort(by);
        return all;
    }

    Optional<Place> center(Incident inc) {
        Double lat = inc.senior.lat(), lng = inc.senior.lng();
        if (lat == null || lng == null) return Optional.empty();
        Place best = null;
        for (JsonNode it : geo.file("social").path("centers")) {
            double km = GeoData.km(lat, lng, it.get("lat").asDouble(), it.get("lng").asDouble());
            if (best == null || km < best.km())
                best = new Place(it.path("name").asText(), "경로당", it.path("addr").asText(null),
                        it.path("gu").asText("") + "청 " + it.path("dept").asText("") + " " + it.path("deptTel").asText(""), km, List.of(), List.of());
        }
        if (best == null) return Optional.empty();
        return Optional.of(new Place(best.name(), best.kind(), best.addr(), best.tel(), Math.round(best.km() * 10) / 10.0, List.of(), List.of()));
    }

    // ---------- 봄이 (어머님) ----------

    /** 말벗을 열 때: 열린 심리고립 사고가 있고 오늘 아직 안 물었으면 질문 (없으면 null) */
    public Reply ask(long seniorId) {
        String w = waitingFor(seniorId);
        if (w != null) return new Reply(null, w.equals("LIKE") ? LIKES.stream().map(Like::button).toList() : YES_NO);   // 답 기다리는 중: 버튼만 다시
        Incident open = incidentsRef.getObject().openOf(seniorId).filter(i -> i.type() == IncidentType.ISOLATION).orElse(null);
        if (open == null || !askable(open)) return null;   // 읽기만 먼저 (물을 게 없으면 사고 화면을 건드리지 않는다)
        return withOpen(seniorId, inc -> {
            if (!askable(inc)) return null;
            inc.memo("sm:stage", Stage.ASKED.name());
            inc.memo("sm:askedOn", LocalDate.now().toString());
            inc.memo("sm:waiting", "LIKE");
            return new Reply(QUESTION, LIKES.stream().map(Like::button).toList());
        });
    }

    /** 치료·회복 에이전트가 준비를 마쳤고, 아직 답을 못 들었고, 오늘 안 물었고, '다음에요'에서 2주가 지났으면 */
    private static boolean askable(Incident inc) {
        if (inc.memoText("sm:ready") == null) return false;
        Stage s = stageOrNull(inc);
        if (s != null && s != Stage.LATER && s != Stage.ASKED) return false;
        if (s == Stage.LATER && LocalDate.parse(inc.memoText("sm:laterOn")).plusDays(14).isAfter(LocalDate.now())) return false;
        return !LocalDate.now().toString().equals(inc.memoText("sm:askedOn"));
    }

    /** 봄이 질문의 답을 기다리는 중인지 */
    public boolean waiting(long seniorId) { return waitingFor(seniorId) != null; }

    /** 읽기만 (사고 화면을 다시 보내지 않게 update 를 쓰지 않는다) */
    private String waitingFor(long seniorId) {
        return incidentsRef.getObject().openOf(seniorId).filter(i -> i.type() == IncidentType.ISOLATION)
                .map(i -> i.memoText("sm:waiting")).orElse(null);
    }

    public boolean isButton(String said) {
        return YES_NO.contains(said) || LIKES.stream().anyMatch(l -> l.button().equals(said));
    }

    /** 어머님 답 → 봄이 답 (+ 다음 버튼). 기다리는 질문이 없으면 null */
    public Reply answer(long seniorId, String said) {
        List<Runnable> after = new ArrayList<>();
        Reply r = withOpen(seniorId, inc -> {
            String w = inc.memoText("sm:waiting");
            if (w == null) return null;
            String t = said == null ? "" : said.replace(" ", "");
            if (w.equals("LIKE")) {
                Like like = like(t);
                inc.memo("sm:like", like.button());
                Place p = halls(inc, like.kind()).stream().findFirst().orElse(null);
                if (p == null) {
                    inc.memo("sm:waiting", null);
                    return new Reply("그러시군요. 좋아하시는 걸 하시면서 지내시면 봄이도 좋아요.", List.of());
                }
                inc.memo("sm:place", p.name());
                inc.memo("sm:waiting", "OFFER");
                inc.memo("sm:stage", Stage.OFFERED.name());
                return new Reply(like.nice() + " 집 가까운 " + p.name() + "에 " + label(like) + "이 있는지 알아봐 드릴까요?", YES_NO);
            }
            // OFFER
            inc.memo("sm:waiting", null);
            if (t.contains("다음") || t.contains("싫") || t.contains("아니") || t.contains("괜찮")) {
                inc.memo("sm:stage", Stage.LATER.name());
                inc.memo("sm:laterOn", LocalDate.now().toString());
                return new Reply("네, 알겠어요. 나중에 마음 생기시면 언제든 말씀해 주세요.", List.of());
            }
            inc.memo("sm:stage", Stage.WANTS.name());
            inc.say(AgentKind.CARE.name(), "복지관 연결 진행 1/3 · 어머님이 봄이에게 알아봐 달라고 하셨어요 · 물어볼 가족을 정해요");
            long id = inc.id;
            String place = inc.memoText("sm:place"), what = label(likeOf(inc));
            CustomCare.Owner o = CustomCare.owner(inc);
            after.add(() -> push(id, "어머님이 알아봐 달라고 하셨어요", place + " " + what + " · " + (o == null ? "누가 물어볼지 정해요" : "담당 " + o.name() + " 님")));
            return new Reply("네, 자녀분들께 알아봐 달라고 할게요. 알게 되면 봄이가 말씀드릴게요.", List.of());
        });
        after.forEach(Runnable::run);
        return r;
    }

    /** 자녀가 프로그램을 확인하면 봄이가 어머님께 한 번 알린다. 알릴 게 없으면 null */
    public String parentNotice(long seniorId) {
        return withOpen(seniorId, inc -> {
            if (stageOrNull(inc) != Stage.FOUND || inc.memoText("sm:told") != null) return null;
            inc.memo("sm:told", LocalDate.now().toString());
            Long by = longOf(inc.memoText("sm:by"));
            return inc.memoText("sm:place") + "에 " + Ko.iGa(inc.memoText("sm:program")) + " 있대요. "
                    + (by == null ? "" : inc.nameOf(by) + " 님이 처음엔 같이 가 드린대요. ") + "가서 재미없으시면 안 가셔도 돼요.";
        });
    }

    // ---------- 가족 ----------

    public View view(long incidentId) { return incidentsRef.getObject().update(incidentId, this::view); }

    View view(Incident inc) {
        Stage s = stageOrNull(inc);
        boolean shared = s != null && s.ordinal() >= Stage.WANTS.ordinal();   // 어머님이 "좋아요"를 누른 뒤에만 관심사·장소를 보여 준다
        Like like = shared ? likeOf(inc) : null;
        Place place = shared ? halls(inc, null).stream().filter(p -> p.name().equals(inc.memoText("sm:place"))).findFirst().orElse(null) : null;
        Long by = longOf(inc.memoText("sm:by"));
        String program = inc.memoText("sm:program");
        List<Step> steps = new ArrayList<>();
        String[][] rows = {
                {"봄이가 어머님께 여쭤보기", s == null ? "다음 대화에서 좋아하시는 걸 여쭤봐요" : s == Stage.LATER ? "어머님이 '다음에요' 하셨어요 · 2주 뒤 다시 여쭤봐요"
                        : !shared ? "여쭤보는 중이에요" : "어머님이 '" + like.button() + "'라고 하셨어요"},
                {"복지관에 물어보기", by != null ? inc.nameOf(by) + " 님이 물어봐요" : owner(inc)},
                {"프로그램 확인", program == null ? "요일 · 시간 · 비용을 알아봐요" : program},
                {"첫 방문 같이 가기", s == Stage.JOINED ? "다녀오셨어요" : "처음 한 번은 가족이 같이 가요"}};
        int at = s == null || !shared ? 0 : s == Stage.WANTS || s == Stage.ASKING ? 1 : s == Stage.FOUND ? 3 : 4;   // 물어보는 동안은 1단계, 확인하면 프로그램 확인까지 끝
        for (int i = 0; i < rows.length; i++) steps.add(new Step(rows[i][0], rows[i][1], i < at ? "DONE" : i == at ? "NOW" : "NEXT"));
        String script = place == null ? null
                : "안녕하세요, " + inc.senior.gu() + "에 사시는 어머님 일로 전화드렸어요. 어머님이 " + label(like) + " 같은 프로그램에 관심이 있으신데, "
                + "어르신이 처음 오셔도 참여할 수 있는 프로그램이 있을까요? 요일과 시간, 비용도 알려 주세요.";
        return new View(inc.id, s == null ? null : s.name(), like == null ? null : like.button(), like == null ? null : label(like), place,
                shared ? List.of() : nearby(inc), by, by == null ? null : inc.nameOf(by), program, script, steps, NOTE, CustomCare.owner(inc));
    }

    /** "제가 물어볼게요" */
    public View take(long incidentId, long guardianId) {
        View v = incidentsRef.getObject().update(incidentId, inc -> {
            Guardian me = member(inc, guardianId);
            Stage s = stageOrNull(inc);
            if (s == null || s.ordinal() < Stage.WANTS.ordinal()) throw new CareException("어머님 답을 먼저 기다려요");
            if (s.ordinal() > Stage.ASKING.ordinal()) throw new CareException("이미 확인했어요");
            inc.memo("sm:stage", Stage.ASKING.name());
            inc.memo("sm:by", String.valueOf(me.id()));
            inc.memo("sm:takenOn", LocalDate.now().toString());
            inc.say(me.name(), "복지관 · 제가 " + inc.memoText("sm:place") + "에 물어볼게요");
            inc.say(AgentKind.CARE.name(), "복지관 연결 진행 2/3 · 물어볼 가족이 정해졌어요");
            deadlines(inc);
            return view(inc);
        });
        push(incidentId, "복지관 물어보기", v.assigneeName() + " 님이 " + v.place().name() + "에 물어봐요");
        return v;
    }

    /** 물어본 사람이 프로그램을 적는다 → 첫 방문 같이 가기 마감 · 봄이가 어머님께 알림 */
    public View found(long incidentId, long guardianId, String program) {
        if (program == null || program.isBlank()) throw new CareException("프로그램 이름과 요일·시간을 적어 주세요");
        return incidentsRef.getObject().update(incidentId, inc -> {
            Guardian me = member(inc, guardianId);
            if (stageOrNull(inc) != Stage.ASKING) throw new CareException("복지관에 물어볼 사람을 먼저 정해요");
            inc.memo("sm:stage", Stage.FOUND.name());
            inc.memo("sm:program", program.strip());
            inc.memo("sm:foundOn", LocalDate.now().toString());
            inc.say(me.name(), "복지관 · " + inc.memoText("sm:place") + " " + program.strip() + " · 처음엔 제가 같이 갈게요");
            inc.say(AgentKind.CARE.name(), "복지관 연결 진행 3/3 · 프로그램을 확인했어요 · 봄이가 어머님께 알려 드려요");
            deadlines(inc);
            return view(inc);
        });
    }

    /** 첫 방문 다녀옴 */
    public View joined(long incidentId, long guardianId) {
        return incidentsRef.getObject().update(incidentId, inc -> {
            Guardian me = member(inc, guardianId);
            if (stageOrNull(inc) != Stage.FOUND) throw new CareException("프로그램을 먼저 확인해요");
            inc.memo("sm:stage", Stage.JOINED.name());
            inc.say(me.name(), "복지관 · 어머님이랑 첫 방문 다녀왔어요");
            inc.say(AgentKind.CARE.name(), "복지관 연결 · 첫 방문을 마쳤어요 · 봄이가 다녀오신 이야기를 여쭤볼게요");
            deadlines(inc);
            return view(inc);
        });
    }

    // ---------- 시연 ----------

    /** 관제 시연 버튼: 오늘 이미 여쭤봤어도 봄이가 다시 여쭤보게 한다 */
    public Map<String, Object> demoAsk(long seniorId) {
        Boolean ok = withOpen(seniorId, inc -> {
            if (inc.memoText("sm:ready") == null) throw new CareException("치료·회복 에이전트가 아직 준비 전이에요 (연락 사다리를 먼저 끝내요)");
            inc.memo("sm:askedOn", null);
            inc.memo("sm:waiting", null);
            if (stageOrNull(inc) == Stage.LATER || stageOrNull(inc) == Stage.OFFERED) inc.memo("sm:stage", Stage.ASKED.name());
            return true;
        });
        if (ok == null) throw new CareException("진행 중인 심리고립 사고가 없어요");
        return Map.of("ok", true, "hint", "어머님 앱에서 말벗 봄이를 열면 질문이 나와요");
    }

    // ---------- 마감 (ToolBox.isolationDeadlines 가 부른다) ----------

    public static List<String[]> deadlineRows(Incident inc) {
        Stage s = stageOrNull(inc);
        if (s == null || s.ordinal() < Stage.ASKING.ordinal()) return List.of();
        String place = inc.memoText("sm:place");
        List<String[]> out = new ArrayList<>();
        // title, due, label, owner, done
        out.add(new String[]{"복지관에 물어보기 · " + place, LocalDate.parse(inc.memoText("sm:takenOn")).plusDays(1).toString(), null,
                inc.memoText("sm:by"), String.valueOf(s.ordinal() >= Stage.FOUND.ordinal())});
        if (inc.memoText("sm:program") != null)
            out.add(new String[]{"첫 방문 같이 가기 · " + place, LocalDate.parse(inc.memoText("sm:foundOn")).plusDays(7).toString(), inc.memoText("sm:program"),
                    inc.memoText("sm:by"), String.valueOf(s == Stage.JOINED)});
        return out;
    }

    // ---------- 도움 ----------

    private <T> T withOpen(long seniorId, java.util.function.Function<Incident, T> fn) {
        IncidentService incidents = incidentsRef.getObject();
        Optional<Incident> open = incidents.openOf(seniorId);
        if (open.isEmpty() || open.get().type() != IncidentType.ISOLATION) return null;
        return incidents.update(open.get().id, fn);
    }

    static Like like(String said) {
        String t = said == null ? "" : said.replace(" ", "");
        for (Like l : LIKES) if (l.button().replace(" ", "").equals(t)) return l;
        if (t.contains("노래") || t.contains("트로트") || t.contains("음악")) return LIKES.get(0);
        if (t.contains("이야기") || t.contains("수다") || t.contains("사람") || t.contains("친구")) return LIKES.get(1);
        if (t.contains("산책") || t.contains("걷") || t.contains("체조") || t.contains("운동")) return LIKES.get(2);
        if (t.contains("배우") || t.contains("스마트폰") || t.contains("공부") || t.contains("한글")) return LIKES.get(3);
        return LIKES.get(4);
    }

    /** 역할 카드 '주민센터·복지관 담당'이 있으면 그 사람 */
    private static String owner(Incident inc) {
        CustomCare.Owner o = CustomCare.owner(inc);
        if (o == null) return "누가 전화할지 정해요";
        return o.accepted() ? o.name() + " 님이 주민센터·복지관 담당이에요" : "주민센터·복지관 담당으로 " + o.name() + " 님께 제안했어요";
    }

    private static Like likeOf(Incident inc) { return like(inc.memoText("sm:like")); }

    private static String label(Like l) { return l == null ? "모임" : l.label(); }

    static Stage stageOrNull(Incident inc) {
        String st = inc.memoText("sm:stage");
        return st == null ? null : Stage.valueOf(st);
    }

    private void deadlines(Incident inc) {
        ToolBox tools = toolsRef.getIfAvailable();
        if (tools != null) tools.all().get("makeDeadlines").run(inc);
    }

    private void push(long incidentId, String title, String body) {
        if (notifier == null) return;
        try {
            IncidentView v = incidentsRef.getObject().view(incidentId);
            notifier.direct(v.family().stream().map(Guardian::id).toList(), v.seniorName() + " · " + title, body, "social-" + incidentId,
                    Map.of("incidentId", String.valueOf(incidentId)));
        } catch (RuntimeException ignored) { /* 알림 실패는 흐름을 막지 않는다 */ }
    }

    private static Guardian member(Incident inc, long id) {
        return inc.guardian(id).orElseThrow(() -> new CareException("이 가구의 자녀가 아님: " + id));
    }

    private static List<String> texts(JsonNode arr) {
        List<String> out = new ArrayList<>();
        arr.forEach(n -> out.add(n.asText()));
        return out;
    }

    private static Long longOf(String s) { return s == null ? null : Long.valueOf(s); }
}
