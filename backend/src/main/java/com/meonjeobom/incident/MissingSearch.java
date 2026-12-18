package com.meonjeobom.incident;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.location.LocationService;
import com.meonjeobom.location.UsualRange;
import com.meonjeobom.push.Notifier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 안전실종 중재 (계획서 표 8 ④ 중재 "실종 발생 시 온 가족 실시간 위치 공유 및 수색 현황 브리핑").
 *
 * 1. 온가족 위치 공유: 수색하는 자녀가 앱에서 켜면 그 자녀 위치를 같은 사고의 가족끼리만 본다.
 *    실종 사고 동안만 쓰고, 찾았거나 사고가 닫히면 바로 지운다. 관제에는 좌표 없이 '수색 중 N명'만.
 * 2. 찾아본 곳: '집 주변' + 신고 정보의 '자주 가시던 곳'. 누른 자리가 그곳 300m 안이면 '현장 확인'.
 * 3. 수색 현황 브리핑: 찾아본 곳이 생기거나 공유를 켜고 끌 때, 그리고 10분마다 중재 에이전트가 가족 모두에게 같은 내용을 보낸다.
 *    문장은 코드가 사실로 조립하고, 아직 안 본 곳은 가장 가까이 있는 자녀에게 권한다 (거리 계산).
 * 서버를 다시 켜면 수색 위치는 남기지 않는다 (일부러 저장하지 않음).
 */
@Service
public class MissingSearch {

    public record Spot(String name, Double lat, Double lng, boolean example) {}
    public record Check(long by, String byName, LocalDateTime at, boolean onSite) {}
    public record Pos(double lat, double lng, LocalDateTime at) {}

    public record Member(long id, String name, String relation, boolean sharing, Double lat, Double lng, String at,
                         Double kmToSenior, String role, boolean me) {}
    public record Place(String name, Double lat, Double lng, boolean checked, String by, String at, boolean onSite,
                        String suggest, boolean example) {}
    public record SeniorPos(Double lat, Double lng, String at, boolean visible, String message) {}
    public record View(long incidentId, boolean active, SeniorPos senior, List<Member> members, List<Place> places,
                       String brief, String briefAt, int briefs, String note) {}

    static final double ON_SITE_KM = 0.3;
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private static final class Board {
        final Map<Long, Pos> pos = new ConcurrentHashMap<>();
        final Map<String, Check> checks = new ConcurrentHashMap<>();
        volatile String brief;
        volatile LocalDateTime briefAt;
        volatile int briefs;
        volatile boolean dirty;
    }

    private final Profiles profiles;
    private final MissingKit kit;
    @Autowired(required = false) private LocationService location;
    @Autowired(required = false) private Notifier notifier;
    @Autowired private ObjectProvider<IncidentService> incidentsRef;

    private final Map<Long, Board> boards = new ConcurrentHashMap<>();

    public MissingSearch(Profiles profiles, MissingKit kit) {
        this.profiles = profiles;
        this.kit = kit;
    }

    // ---------- 가족 ----------

    public View view(long incidentId, long guardianId) {
        IncidentView v = mine(incidentId, guardianId);
        return build(v, guardianId);
    }

    /** 내 위치 공유하며 찾기: sharing=false 면 내 위치를 지운다 */
    public View report(long incidentId, long guardianId, Double lat, Double lng, boolean sharing) {
        IncidentView v = active(incidentId, guardianId);
        Board b = board(incidentId);
        boolean was = b.pos.containsKey(guardianId);
        if (!sharing) b.pos.remove(guardianId);
        else {
            if (lat == null || lng == null || Math.abs(lat) > 90 || Math.abs(lng) > 180) throw new CareException("위치가 없어요");
            b.pos.put(guardianId, new Pos(lat, lng, LocalDateTime.now()));
        }
        if (was != sharing) {
            String who = name(v, guardianId);
            say(incidentId, who, sharing ? "수색 위치 공유를 켰어요" : "수색 위치 공유를 껐어요");
            brief(v, false);
        } else b.dirty = true;
        return build(v, guardianId);
    }

    /** 여기 찾아봤어요 */
    public View check(long incidentId, long guardianId, String place) {
        IncidentView v = active(incidentId, guardianId);
        Spot s = spots(v).stream().filter(x -> x.name().equals(place)).findFirst().orElseThrow(() -> new CareException("목록에 없는 곳이에요: " + place));
        Board b = board(incidentId);
        Pos me = b.pos.get(guardianId);
        boolean onSite = me != null && s.lat() != null && UsualRange.km(me.lat(), me.lng(), s.lat(), s.lng()) <= ON_SITE_KM;
        b.checks.put(s.name(), new Check(guardianId, name(v, guardianId), LocalDateTime.now(), onSite));
        say(incidentId, name(v, guardianId), s.name() + " 찾아봤어요" + (onSite ? " (현장)" : ""));
        brief(v, true);
        return build(v, guardianId);
    }

    // ---------- 브리핑 (중재 에이전트) ----------

    /** 10분마다: 찾는 중이고 공유 중인 가족이 있으면 브리핑. 찾았거나 닫힌 사고의 위치는 지운다 */
    @Scheduled(initialDelay = 120_000, fixedDelay = 600_000)
    public void tick() {
        IncidentService incidents = incidentsRef.getIfAvailable();
        if (incidents == null) return;
        for (Long id : List.copyOf(boards.keySet())) {
            IncidentView v;
            try { v = incidents.view(id); } catch (RuntimeException e) { boards.remove(id); continue; }
            if (!searching(v)) { boards.get(id).pos.clear(); continue; }
            if (!boards.get(id).pos.isEmpty()) brief(v, false);
        }
    }

    /** 브리핑 문장을 만들고 가족 모두에게 보낸다. 관제에는 '몇 번째·몇 명·몇 곳'만 */
    String brief(IncidentView v, boolean push) {
        Board b = board(v.incidentId());
        View w = build(v, -1);
        StringBuilder t = new StringBuilder("수색 현황 " + LocalDateTime.now().format(HM));
        SeniorPos sp = w.senior();
        if (sp.lat() != null) t.append(" · ").append(v.seniorName()).append(" 마지막 위치 ").append(hm(sp.at())).append(homeKm(v, sp));
        for (Member m : w.members()) {
            List<String> parts = new ArrayList<>();
            w.places().stream().filter(p -> p.checked() && m.name().equals(p.by())).forEach(p -> parts.add(p.name() + " 봤어요" + (p.onSite() ? " (현장)" : "")));
            if (m.sharing() && m.kmToSenior() != null) parts.add("지금 마지막 위치에서 " + m.kmToSenior() + "km");
            else if (m.sharing()) parts.add("위치 공유 중");
            if (parts.isEmpty() && m.role() != null) parts.add(m.role());
            if (!parts.isEmpty()) t.append("\n").append(m.name()).append(" · ").append(String.join(" · ", parts));
        }
        v.timeline().stream().filter(x -> x.text().startsWith("경찰 진행: ")).reduce((a, c) -> c)
                .ifPresent(x -> t.append("\n경찰 · ").append(x.text().substring(7)));
        List<Place> left = w.places().stream().filter(p -> !p.checked()).toList();
        if (left.isEmpty()) t.append("\n아는 곳은 다 찾아봤어요 · 112에 범위를 넓혀 달라고 해 주세요");
        else {
            t.append("\n아직 안 본 곳: ").append(String.join(", ", left.stream().map(Place::name).toList()));
            left.stream().filter(p -> p.suggest() != null).findFirst().ifPresent(p -> t.append(" → ").append(p.suggest()));
        }
        b.brief = t.toString();
        b.briefAt = LocalDateTime.now();
        b.briefs++;
        b.dirty = false;
        IncidentService incidents = incidentsRef.getObject();
        incidents.agentSay(v.incidentId(), AgentKind.MEDIATOR.name(), b.brief);
        long sharing = w.members().stream().filter(Member::sharing).count();
        long checked = w.places().stream().filter(Place::checked).count();
        incidents.agentSay(v.incidentId(), AgentKind.MEDIATOR.name(),
                "수색 브리핑 " + b.briefs + "번째 · 수색 중 가족 " + sharing + "명 · 찾아본 곳 " + checked + "/" + w.places().size());
        if (push && notifier != null)
            notifier.direct(v.family().stream().map(Guardian::id).toList(), v.seniorName() + " · 수색 현황",
                    b.brief.substring(b.brief.indexOf('\n') + 1).replace('\n', ' '),
                    "missing-" + v.incidentId(), Map.of("kind", "INCIDENT", "incidentId", String.valueOf(v.incidentId())));
        return b.brief;
    }

    // ---------- 화면 ----------

    View build(IncidentView v, long me) {
        Board b = board(v.incidentId());
        boolean active = searching(v);
        if (!active) b.pos.clear();
        SeniorPos sp = senior(v, me);
        List<Member> members = new ArrayList<>();
        for (Guardian g : v.family()) {
            Pos p = b.pos.get(g.id());
            Double km = p == null || sp.lat() == null ? null : round(UsualRange.km(p.lat(), p.lng(), sp.lat(), sp.lng()));
            String role = v.roles() == null ? null : v.roles().stream().filter(r -> Objects.equals(r.assignee() != null ? r.assignee() : r.suggested(), g.id())).map(RoleCard::title).findFirst().orElse(null);
            members.add(new Member(g.id(), g.name(), g.relation(), p != null, p == null ? null : p.lat(), p == null ? null : p.lng(),
                    p == null ? null : p.at().toString(), km, role, g.id() == me));
        }
        List<Place> places = new ArrayList<>();
        for (Spot s : spots(v)) {
            Check c = b.checks.get(s.name());
            String suggest = null;
            if (c == null && s.lat() != null) {
                Member near = null;
                double best = Double.MAX_VALUE;
                for (Member m : members) {
                    if (!m.sharing()) continue;
                    double d = UsualRange.km(m.lat(), m.lng(), s.lat(), s.lng());
                    if (d < best) { best = d; near = m; }
                }
                if (near != null) suggest = s.name() + "에 가장 가까운 " + near.name() + "(" + round(best) + "km)에게 권해요";
            }
            places.add(new Place(s.name(), s.lat(), s.lng(), c != null, c == null ? null : c.byName(), c == null ? null : c.at().toString(),
                    c != null && c.onSite(), suggest, s.example()));
        }
        boolean example = places.stream().anyMatch(Place::example);
        String note = "수색 위치는 이 사고의 가족끼리만 보고, 찾으면 바로 지워요" + (example ? " · 자주 가시던 곳 위치는 시연 예시예요" : "");
        return new View(v.incidentId(), active, sp, List.copyOf(members), List.copyOf(places), b.brief,
                b.briefAt == null ? null : b.briefAt.toString(), b.briefs, note);
    }

    /** 어머님 마지막 위치: 어머님이 위치를 보여 주기로 한 자녀에게만 (브리핑 문장은 가족 모두에게 가므로 시각·거리만) */
    private SeniorPos senior(IncidentView v, long me) {
        if (location == null) return new SeniorPos(null, null, null, false, "위치 공유를 쓰지 않아요");
        var trail = location.trailIfShared(v.seniorId());
        if (trail.isEmpty()) return new SeniorPos(null, null, null, false, "어머님 위치 공유가 꺼져 있어요");
        var last = trail.get(trail.size() - 1);
        boolean visible = me < 0 || location.viewers(v.seniorId()).contains(me);
        return visible ? new SeniorPos(last.lat(), last.lng(), last.at().toString(), true, null)
                : new SeniorPos(null, null, last.at().toString(), false, "어머님이 위치를 보여 주기로 한 자녀만 지도에서 봐요");
    }

    /** 찾아볼 곳: 집 주변 + 신고 정보의 자주 가시던 곳. 시연 가구는 예시 좌표 (오늘 예시 동선 위) */
    List<Spot> spots(IncidentView v) {
        SeniorInfo s = profiles.senior(v.seniorId());
        List<Spot> out = new ArrayList<>();
        out.add(new Spot("집 주변", s.lat(), s.lng(), false));
        String places = kit.places(v.seniorId());
        if (places == null) return out;
        boolean demo = v.seniorId() == profiles.demoSeniorId() && s.lat() != null;
        for (String p : places.split("[·,/]")) {
            String n = p.strip();
            if (n.isEmpty() || out.stream().anyMatch(x -> x.name().equals(n))) continue;
            double[] off = demo ? DEMO_SPOTS.get(n) : null;
            out.add(off == null ? new Spot(n, null, null, false) : new Spot(n, s.lat() + off[0], s.lng() + off[1], true));
        }
        return out;
    }

    /** 시연 가구 예시 동선(LocationService.seedDemo)의 시장·공원·경로당 자리 */
    private static final Map<String, double[]> DEMO_SPOTS = Map.of(
            "중앙시장", new double[]{0.0024, 0.0015}, "남산공원 산책로", new double[]{0.0027, 0.0043}, "동네 경로당", new double[]{-0.0005, 0.0030});

    // ---------- 시연 ----------

    /** 관제 시연: 형제 위치를 움직인다. 1번째: 공유 시작 · 2번째: 가까운 자녀가 첫 장소에 도착해 '찾아봤어요' · 3번째: 다음 장소 */
    public Map<String, Object> demoMove() {
        IncidentService incidents = incidentsRef.getIfAvailable();
        if (incidents == null) return Map.of("moved", 0);
        IncidentView v = incidents.all().stream().filter(this::searching).findFirst().orElse(null);
        if (v == null) return Map.of("moved", 0, "message", "찾는 중인 실종 사고가 없어요");
        SeniorInfo s = profiles.senior(v.seniorId());
        if (s.lat() == null) return Map.of("moved", 0);
        Board b = board(v.incidentId());
        List<Guardian> fam = v.family();
        List<Spot> todo = spots(v).stream().filter(x -> x.lat() != null && !b.checks.containsKey(x.name())).toList();
        int step = b.checks.size();
        if (b.pos.isEmpty()) {
            // 모두 집 근처에서 출발 (조금씩 떨어진 자리)
            for (int i = 0; i < fam.size(); i++) b.pos.put(fam.get(i).id(), new Pos(s.lat() - 0.002 + 0.0012 * i, s.lng() - 0.0015 * i, LocalDateTime.now()));
            fam.forEach(g -> say(v.incidentId(), g.name(), "수색 위치 공유를 켰어요"));
            brief(v, false);
            return Map.of("moved", fam.size(), "step", "공유 시작");
        }
        if (todo.isEmpty()) return Map.of("moved", 0, "message", "예시 장소를 다 찾아봤어요");
        Spot next = todo.get(0);
        Guardian who = fam.get(step % fam.size());
        b.pos.put(who.id(), new Pos(next.lat() + 0.0004, next.lng() - 0.0003, LocalDateTime.now()));
        for (Guardian g : fam) if (g.id() != who.id()) {
            Pos p = b.pos.get(g.id());
            if (p != null) b.pos.put(g.id(), new Pos(p.lat() + 0.0008, p.lng() + 0.0006, LocalDateTime.now()));
        }
        check(v.incidentId(), who.id(), next.name());
        return Map.of("moved", fam.size(), "step", who.name() + " · " + next.name());
    }

    public void reset() { boards.clear(); }

    /** 찾은 뒤 중재 에이전트 칸: 누가 어디를 찾아봤는지 · 브리핑 몇 번 (계획서 표 5 ④ 중재: 실시간 위치 공유·수색 현황 브리핑) */
    public com.meonjeobom.incident.engine.Tool.Result summary(long incidentId) {
        Board b = boards.get(incidentId);
        if (b == null || (b.checks.isEmpty() && b.briefs == 0)) return com.meonjeobom.incident.engine.Tool.Result.none();
        Set<String> who = new LinkedHashSet<>();
        List<Finding> f = new ArrayList<>();
        b.checks.entrySet().stream().sorted(Map.Entry.comparingByValue(Comparator.comparing(Check::at))).forEach(e -> {
            Check c = e.getValue();
            who.add(c.byName());
            f.add(new Finding(c.at().format(HM) + " · " + c.byName() + " · " + e.getKey() + " 찾아봤어요" + (c.onSite() ? " (현장에서)" : ""), Source.now("수색 현황 (가족만)")));
        });
        f.add(new Finding("브리핑 " + b.briefs + "번 · 형제 모두에게 같은 내용으로 보냈어요 (누가 어디를 봤는지 · 마지막 위치에서 얼마나 떨어졌는지) · 관제에는 몇 명·몇 곳만",
                Source.of("함께이음 수색 현황 브리핑 (코드)")));
        f.add(new Finding("찾은 뒤 형제 위치는 지웠어요 · 위치 공유는 찾는 동안만", Source.of("함께이음 위치 공유 규칙")));
        String head = "수색 현황 브리핑 " + b.briefs + "번 · " + (who.isEmpty() ? "" : Ko.iGa(String.join("·", who)) + " ") + b.checks.size() + "곳을 나눠 찾아봤어요";
        return new com.meonjeobom.incident.engine.Tool.Result(head, f);
    }

    // ---------- 내부 ----------

    private Board board(long id) { return boards.computeIfAbsent(id, k -> new Board()); }

    private boolean searching(IncidentView v) {
        return "MISSING".equals(v.type()) && !"CLOSED".equals(v.stage()) && v.timeline().stream().noneMatch(t -> t.text().startsWith("찾았어요"));
    }

    private IncidentView mine(long incidentId, long guardianId) {
        IncidentService incidents = incidentsRef.getIfAvailable();
        if (incidents == null) throw new CareException("사고 서비스가 없어요");
        IncidentView v = incidents.view(incidentId);
        if (!"MISSING".equals(v.type())) throw new CareException("수색 현황은 실종 사고에만 있어요");
        if (v.family().stream().noneMatch(g -> g.id() == guardianId)) throw new CareException("이 가구의 자녀가 아님: " + guardianId);
        return v;
    }

    private IncidentView active(long incidentId, long guardianId) {
        IncidentView v = mine(incidentId, guardianId);
        if (!searching(v)) throw new CareException("이미 찾았거나 끝난 사고예요 · 수색 위치는 지웠어요");
        return v;
    }

    private void say(long incidentId, String who, String text) { incidentsRef.getObject().agentSay(incidentId, who, text); }

    private static String name(IncidentView v, long id) { return v.family().stream().filter(g -> g.id() == id).map(Guardian::name).findFirst().orElse("가족"); }

    private String homeKm(IncidentView v, SeniorPos sp) {
        SeniorInfo s = profiles.senior(v.seniorId());
        return s.lat() == null ? "" : " (집에서 " + round(UsualRange.km(s.lat(), s.lng(), sp.lat(), sp.lng())) + "km)";
    }

    private static String hm(String at) {
        try {
            LocalDateTime t = LocalDateTime.parse(at);
            long m = Math.max(0, Duration.between(t, LocalDateTime.now()).toMinutes());
            return t.format(HM) + "(" + (m < 60 ? m + "분 전" : m / 60 + "시간 전") + ")";
        } catch (RuntimeException e) { return ""; }
    }

    private static double round(double km) { return Math.round(km * 10) / 10.0; }
}
