package com.meonjeobom.incident;

import com.fasterxml.jackson.core.type.TypeReference;
import com.meonjeobom.care.CareException;
import com.meonjeobom.external.MapLive;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.incident.engine.Tool;
import com.meonjeobom.location.LocationService;
import com.meonjeobom.location.UsualRange;
import com.meonjeobom.push.Notifier;
import com.meonjeobom.state.StateStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 안전실종 행정 (계획서 표 8 ④ 행정 "경찰청 실종자 시스템 연계 및 지자체 관제 센터 공조 요청").
 * 민간 앱이 경찰 시스템에 직접 신고를 넣는 공개 경로는 없다. 그래서 경찰이 바로 움직이게 '준비'까지 한다.
 *
 * 1. 실종 신고 정보 한 장: 112·지구대에 불러 줄 내용 (이름, 치매 여부, 드시는 약, 마지막 위치·시각, 키·체격, 특징, 오늘 옷차림, 자주 가시던 곳, 지문 사전등록)
 *    코드가 아는 칸은 채우고, 모르는 칸(오늘 옷차림 등)은 가족이 채운다. 가족만 본다 (관제에는 '준비됨·빈칸 수'만).
 * 2. 실종경보 발령 확인: 경찰청 안전Dream 실종경보를 사고를 연 뒤 다시 본다. 서울 치매 어르신 경보 건수가 늘면 가족 모두에게
 *    "어머님 건인지 112에 확인하세요"라고 알린다. 다른 실종자의 이름·사진·주소는 읽지도 보여 주지도 않는다 (건수만).
 * 3. 지문 등 사전등록 여부: 가족이 표시한다. 돼 있으면 경찰이 바로 신원을 확인할 수 있다고 알려 준다.
 */
@Service
public class MissingKit {

    /** 부모님마다 한 번 적어 두는 것 (사고가 없을 때도) */
    public record Card(String height, String features, String places, boolean fingerprint, LocalDate fingerprintAt,
                       LocalDateTime updatedAt, boolean example) {
        static Card empty() { return new Card(null, null, null, false, null, null, false); }
    }

    /** 사고마다: 오늘 옷차림, 경보 기준 건수, 발령 확인 */
    public record Case(String clothes, Integer amberBase, String amberText, LocalDateTime amberAt, boolean amberDemo) {
        static Case empty() { return new Case(null, null, null, null, false); }
    }

    public record Saved(Map<Long, Card> cards, Map<Long, Case> cases) {}

    /** key: 앱이 고칠 칸 이름 (height·features·places·clothes), 고칠 수 없으면 null */
    public record Line(String label, String value, boolean blank, String key) {}
    public record Amber(boolean issued, String text, LocalDateTime at, boolean demo) {}
    public record Sheet(long incidentId, List<Line> lines, int blanks, String sms, boolean fingerprint, String fingerprintNote,
                        Amber amber, boolean example, String note) {}

    static final String NOTE = "112 신고에 불러 줄 내용이에요 · 가족만 보여요 · 실제 신고는 가족이 112에 해요";
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final Profiles profiles;
    private final MapLive live;
    private final boolean demoMode;
    @Autowired(required = false) private LocationService location;
    @Autowired(required = false) private Notifier notifier;
    @Autowired(required = false) private StateStore store;
    /** IncidentService → PlaybookRunner → ToolBox → MissingKit 이라 직접 주입하면 순환. 쓸 때 꺼낸다 */
    @Autowired private org.springframework.beans.factory.ObjectProvider<IncidentService> incidentsRef;

    private final Map<Long, Card> cards = new ConcurrentHashMap<>();
    private final Map<Long, Case> cases = new ConcurrentHashMap<>();

    public MissingKit(Profiles profiles, MapLive live, @Value("${demo.mode:false}") boolean demoMode) {
        this.profiles = profiles;
        this.live = live;
        this.demoMode = demoMode;
        seedDemo();
    }

    // ---------- 에이전트 도구 (행정) ----------

    /** missing.yml 행정 단계: 신고 정보 한 장을 만들고 빈칸을 센다. 관제에도 보이는 줄이라 개인정보는 쓰지 않는다 */
    public Tool.Result sheetTool(Incident inc) {
        Sheet s = build(inc.id, inc.senior, inc.family, inc.health, inc.openedById);
        amberBaseline(inc.id);
        Source src = Source.of("행정 에이전트 실종 신고 정보 (가족만 보기)");
        List<Finding> f = new ArrayList<>();
        String blanks = s.lines().stream().filter(Line::blank).map(Line::label).reduce((a, b) -> a + "·" + b).orElse("");
        f.add(new Finding("112에 불러 줄 신고 정보 한 장 · " + (s.blanks() == 0 ? "빈칸 없음" : "가족이 채울 칸 " + s.blanks() + "개 (" + blanks + ")"), src));
        f.add(new Finding(s.fingerprint() ? "지문 등 사전등록이 돼 있어요 · 112에 말하면 경찰이 바로 신원을 확인할 수 있어요"
                : "지문 등 사전등록은 아직이에요 · 신고 때 최근 사진을 함께 보내 주세요", Source.of("경찰청 안전Dream · 지문 등 사전등록")));
        f.add(new Finding("경찰 실종경보가 나는지 계속 볼게요 · 나면 가족 모두에게 알려요 (다른 분 정보는 건수만)", Source.of("경찰청 안전Dream 실종경보")));
        return new Tool.Result("112 신고 정보 한 장 · " + (s.blanks() == 0 ? "준비 끝" : "빈칸 " + s.blanks() + "개"), List.copyOf(f));
    }

    // ---------- 가족 ----------

    public Sheet sheet(long incidentId, long guardianId) {
        IncidentView v = mine(incidentId, guardianId);
        SeniorInfo senior = profiles.senior(v.seniorId());
        Health h = profiles.healthOrEmpty(v.seniorId());
        long opener = v.family().stream().filter(g -> g.name().equals(v.openedBy())).map(Guardian::id).findFirst().orElse(guardianId);
        return build(incidentId, senior, v.family(), h, opener);
    }

    /** 키·체격, 생김새 특징, 자주 가시던 곳, 지문 사전등록 (부모님마다 한 번) · 오늘 옷차림 (이번 사고) */
    public Sheet save(long incidentId, long guardianId, Map<String, Object> body) {
        IncidentView v = mine(incidentId, guardianId);
        Card c = cards.getOrDefault(v.seniorId(), Card.empty());
        String height = text(body, "height", c.height()), features = text(body, "features", c.features()), places = text(body, "places", c.places());
        boolean fp = body.containsKey("fingerprint") ? Boolean.TRUE.equals(body.get("fingerprint")) : c.fingerprint();
        LocalDate fpAt = fp ? (c.fingerprint() ? c.fingerprintAt() : LocalDate.now()) : null;
        boolean cardChanged = !Objects.equals(height, c.height()) || !Objects.equals(features, c.features()) || !Objects.equals(places, c.places()) || fp != c.fingerprint();
        if (cardChanged) cards.put(v.seniorId(), new Card(height, features, places, fp, fpAt, LocalDateTime.now(), false));
        if (body.containsKey("clothes")) {
            Case k = cases.getOrDefault(incidentId, Case.empty());
            cases.put(incidentId, new Case(text(body, "clothes", null), k.amberBase(), k.amberText(), k.amberAt(), k.amberDemo()));
        }
        IncidentService incidents = incidentsRef.getIfAvailable();
        if (incidents != null) {
            String who = v.family().stream().filter(g -> g.id() == guardianId).map(Guardian::name).findFirst().orElse("가족");
            List<String> what = new ArrayList<>();
            if (body.containsKey("clothes")) what.add("오늘 옷차림");
            if (body.containsKey("height")) what.add("키·체격");
            if (body.containsKey("features")) what.add("생김새 특징");
            if (body.containsKey("places")) what.add("자주 가시던 곳");
            if (body.containsKey("fingerprint")) what.add(fp ? "지문 사전등록 돼 있음" : "지문 사전등록 안 됨");
            if (!what.isEmpty()) incidents.agentSay(incidentId, who, "실종 신고 정보에 " + String.join("·", what) + "을 적었어요");
        }
        changed();
        return sheet(incidentId, guardianId);
    }

    /** 수색 현황판이 쓰는 '자주 가시던 곳' (없으면 null) */
    /** 가족이 표시한 지문 등 사전등록 여부 (예방 에이전트·마감이 같은 값을 본다) */
    public boolean fingerprint(long seniorId) { return cards.getOrDefault(seniorId, Card.empty()).fingerprint(); }

    public String places(long seniorId) { return cards.getOrDefault(seniorId, Card.empty()).places(); }

    // ---------- 실종경보 발령 확인 ----------

    /** 사고를 연 때의 서울 치매 어르신 경보 건수를 기준으로 둔다 (시연 모드·키 없음이면 기준 없음) */
    void amberBaseline(long incidentId) {
        Case k = cases.getOrDefault(incidentId, Case.empty());
        if (k.amberBase() != null) return;
        Integer n = seoulDementia();
        if (n == null) return;
        cases.put(incidentId, new Case(k.clothes(), n, k.amberText(), k.amberAt(), k.amberDemo()));
        changed();
    }

    /** 3분마다: 찾는 중인 실종 사고가 있으면 경보 건수가 늘었는지 본다 (MapLive 가 5분 캐시라 외부 호출은 늘지 않음) */
    @Scheduled(initialDelay = 60_000, fixedDelay = 180_000)
    public void watch() {
        IncidentService incidents = incidentsRef.getIfAvailable();
        if (incidents == null || demoMode) return;
        for (IncidentView v : incidents.all()) {
            if (!"MISSING".equals(v.type()) || "CLOSED".equals(v.stage()) || found(v)) continue;
            Case k = cases.get(v.incidentId());
            if (k == null || k.amberBase() == null || k.amberText() != null) continue;
            Integer now = seoulDementia();
            if (now != null && now > k.amberBase()) issue(v, now - k.amberBase(), false);
        }
    }

    /** 관제 시연: 경찰이 실종경보를 낸 것처럼 (찾는 중인 실종 사고 모두). 실제 경보는 읽지 않는다 */
    public int demoIssue() {
        IncidentService incidents = incidentsRef.getIfAvailable();
        if (incidents == null) return 0;
        int n = 0;
        for (IncidentView v : incidents.all()) {
            if (!"MISSING".equals(v.type()) || "CLOSED".equals(v.stage()) || found(v)) continue;
            Case k = cases.get(v.incidentId());
            if (k != null && k.amberText() != null) continue;
            issue(v, 1, true);
            n++;
        }
        return n;
    }

    private void issue(IncidentView v, int added, boolean demo) {
        String gu = Optional.ofNullable(profiles.senior(v.seniorId()).gu()).orElse("");
        String text = (demo ? "(시연) " : "") + "사고를 연 뒤 서울에서 치매 어르신 실종경보가 " + added + "건 새로 났어요 · "
                + v.seniorName() + (v.seniorName().endsWith("님") ? "" : "님") + " 건인지 112에 확인해 주세요" + (gu.isBlank() ? "" : " (" + gu + ")");
        Case k = cases.getOrDefault(v.incidentId(), Case.empty());
        cases.put(v.incidentId(), new Case(k.clothes(), k.amberBase(), text, LocalDateTime.now(), demo));
        IncidentService incidents = incidentsRef.getObject();
        incidents.agentSay(v.incidentId(), AgentKind.ADMIN.name(), "실종경보 확인 · " + text);
        incidents.agentSay(v.incidentId(), AgentKind.MEDIATOR.name(), "실종경보 소식을 가족 모두에게 같은 내용으로 알렸어요");
        if (notifier != null)
            notifier.direct(v.family().stream().map(Guardian::id).toList(), v.seniorName() + " · 실종경보 확인",
                    "서울에서 치매 어르신 실종경보가 새로 났어요 · 어머님 건인지 112에 확인해 주세요",
                    "missing-" + v.incidentId(), Map.of("kind", "INCIDENT", "incidentId", String.valueOf(v.incidentId())));
        changed();
    }

    private Integer seoulDementia() {
        if (demoMode) return null;
        try {
            MapLive.Missing m = live.now().missing();
            return m == null ? null : m.dementiaSeoul();
        } catch (RuntimeException e) { return null; }
    }

    private static boolean found(IncidentView v) { return v.timeline().stream().anyMatch(t -> t.text().startsWith("찾았어요")); }

    // ---------- 한 장 만들기 ----------

    Sheet build(long incidentId, SeniorInfo senior, List<Guardian> family, Health health, long openerId) {
        Card c = cards.getOrDefault(senior.id(), Card.empty());
        Case k = cases.getOrDefault(incidentId, Case.empty());
        Health h = health == null ? Health.empty() : health;
        List<Line> lines = new ArrayList<>();
        lines.add(new Line("이름", senior.name(), false, null));
        String dementia = h.conditions().stream().filter(x -> x.contains("치매") || x.contains("알츠하이머") || x.contains("인지")).findFirst().orElse(null);
        boolean healthShared = !h.conditions().isEmpty() || !h.medicines().isEmpty();
        lines.add(new Line("치매 여부", dementia != null ? "있음 · " + dementia : healthShared ? "진단 기록 없음" : "건강 정보 공유 전이라 몰라요", !healthShared, null));
        lines.add(new Line("드시는 약", h.medicines().isEmpty() ? null : String.join(", ", h.medicines()), h.medicines().isEmpty(), null));

        String where = null, whereSms = null;
        if (location != null) {
            var trail = location.trailIfShared(senior.id());
            if (!trail.isEmpty()) {
                var last = trail.get(trail.size() - 1);
                long min = Math.max(0, Duration.between(last.at(), LocalDateTime.now()).toMinutes());
                String fromHome = senior.lat() == null ? "" : String.format(" · 집에서 %.1fkm", UsualRange.km(senior.lat(), senior.lng(), last.lat(), last.lng()));
                where = last.at().format(HM) + " (" + (min < 60 ? min + "분 전" : (min / 60) + "시간 전") + ")" + fromHome + " · 지도에 있음";
                whereSms = last.at().format(HM) + " 위도 " + String.format("%.5f", last.lat()) + " 경도 " + String.format("%.5f", last.lng()) + " 부근";
            }
        }
        lines.add(new Line("마지막 위치·시각", where == null ? "위치 공유가 꺼져 있어요 · 마지막으로 본 곳을 말해 주세요" : where, where == null, null));
        lines.add(new Line("오늘 옷차림", k.clothes(), k.clothes() == null, "clothes"));
        lines.add(new Line("키·체격", c.height(), c.height() == null, "height"));
        lines.add(new Line("생김새 특징", c.features(), c.features() == null, "features"));
        lines.add(new Line("자주 가시던 곳", c.places(), c.places() == null, "places"));
        Guardian opener = family.stream().filter(g -> g.id() == openerId).findFirst().orElse(family.isEmpty() ? null : family.get(0));
        lines.add(new Line("보호자", opener == null ? null : opener.name() + " (" + opener.relation() + ") · 신고하는 휴대폰으로 연락", opener == null, null));
        // 지문 사전등록은 줄이 아니라 앱의 '돼 있어요/안 돼 있어요' 버튼으로 따로 보인다

        int blanks = (int) lines.stream().filter(Line::blank).count();
        // "김순자 어머님" → "김순자(어머니)": 112에는 이름과 누구인지를 짧게
        String nm = senior.name() == null ? "" : senior.name();
        String who = nm.contains("어머님") ? "어머니" : nm.contains("아버님") ? "아버지" : "부모님";
        StringBuilder sms = new StringBuilder("[실종 신고] ").append(nm.replace("어머님", "").replace("아버님", "").strip()).append("(").append(who).append(")");
        if (dementia != null) sms.append(" 치매 있음.");
        else sms.append(".");
        if (whereSms != null) sms.append(" 마지막 위치 ").append(whereSms).append(".");
        if (k.clothes() != null) sms.append(" 옷차림: ").append(k.clothes()).append(".");
        if (c.height() != null) sms.append(" 키·체격: ").append(c.height()).append(".");
        if (c.features() != null) sms.append(" 특징: ").append(c.features()).append(".");
        if (c.places() != null) sms.append(" 자주 가는 곳: ").append(c.places()).append(".");
        if (!h.medicines().isEmpty()) sms.append(" 복용약: ").append(String.join(", ", h.medicines())).append(".");
        if (c.fingerprint()) sms.append(" 지문 사전등록 됨.");
        if (opener != null) sms.append(" 보호자 ").append(opener.name()).append(" 이 번호로 연락 주세요.");

        Amber amber = new Amber(k.amberText() != null, k.amberText() != null ? k.amberText()
                : demoMode || k.amberBase() == null ? "경찰 실종경보가 나면 알려 드려요" : "경찰 실종경보를 보고 있어요 · 아직 새 경보 없음", k.amberAt(), k.amberDemo());
        String fpNote = c.fingerprint() ? "돼 있어요 · 112에 '지문 사전등록 돼 있어요'라고 말하면 경찰이 바로 신원을 확인해요"
                : "안 돼 있으면 신고 때 최근 사진을 함께 보내 주세요 · 찾은 뒤 안전Dream 앱이나 가까운 지구대에서 할 수 있어요";
        return new Sheet(incidentId, List.copyOf(lines), blanks, sms.toString(), c.fingerprint(), fpNote, amber, c.example(),
                NOTE + (c.example() ? " · 키·특징·자주 가시던 곳은 시연 예시예요" : ""));
    }

    private IncidentView mine(long incidentId, long guardianId) {
        IncidentService incidents = incidentsRef.getIfAvailable();
        if (incidents == null) throw new CareException("사고 서비스가 없어요");
        IncidentView v = incidents.view(incidentId);
        if (!"MISSING".equals(v.type())) throw new CareException("실종 신고 정보는 실종 사고에만 있어요");
        if (v.family().stream().noneMatch(g -> g.id() == guardianId)) throw new CareException("이 가구의 자녀가 아님: " + guardianId);
        return v;
    }

    private static String text(Map<String, Object> body, String key, String keep) {
        if (!body.containsKey(key)) return keep;
        Object o = body.get(key);
        String t = o == null ? "" : o.toString().strip();
        if (t.length() > 80) t = t.substring(0, 80);
        return t.isEmpty() ? null : t;
    }

    // ---------- 시연 · 저장 ----------

    /** 시연 가구: 키·특징·자주 가시던 곳·지문 등록은 예시로 채우고, 오늘 옷차림은 비워 둔다 (민지가 시연에서 직접 적음) */
    public void seedDemo() {
        cards.put(profiles.demoSeniorId(), new Card("155cm 정도 · 마른 편", "짧은 흰 파마머리 · 지팡이", "중앙시장 · 남산공원 산책로 · 동네 경로당",
                true, LocalDate.now().minusMonths(8), LocalDateTime.now(), true));
    }

    public void reset() { cards.clear(); cases.clear(); seedDemo(); changed(); }

    private void changed() { if (store != null) store.mark("missingkit", () -> new Saved(Map.copyOf(cards), Map.copyOf(cases))); }

    @EventListener(ApplicationReadyEvent.class)
    public void restore() {
        if (store == null) return;
        store.load("missingkit").ifPresent(n -> {
            try {
                Saved s = store.json().convertValue(n, new TypeReference<Saved>() {});
                if (s.cards() != null) cards.putAll(s.cards());
                if (s.cases() != null) cases.putAll(s.cases());
            } catch (RuntimeException e) { /* 새로 */ }
        });
    }
}
