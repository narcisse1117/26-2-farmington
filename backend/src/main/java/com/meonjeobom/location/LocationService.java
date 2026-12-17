package com.meonjeobom.location;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.Model.Guardian;
import com.meonjeobom.incident.Model.SeniorInfo;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.state.StateStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 부모님 위치 공유.
 * - 부모님이 켜야만 위치를 받는다 (기본 꺼짐). 끄면 쌓인 위치를 지운다.
 * - 부모님이 '보여 줄 자녀'를 고른다. 고르지 않은 자녀는 지도를 못 본다.
 * - 위치는 24시간·500개까지만 둔다.
 * - 평소 범위(이탈 감지)를 위해 날짜별로 '집에서 떨어진 거리'만 7일 남긴다 (좌표는 24시간 뒤 지운다).
 * 예방·중재 에이전트는 {@link #trailIfShared}, {@link #viewers} 로 동의한 범위 안에서만 쓴다.
 */
@Service
public class LocationService {
    private static final Logger log = LoggerFactory.getLogger(LocationService.class);
    static final int MAX_POINTS = 500;
    static final int KEEP_HOURS = 24;

    /** on: 위치 공유 동의 · viewers: 보여 줄 자녀 id */
    public record Share(boolean on, List<Long> viewers, LocalDateTime updatedAt) {
        static Share off() { return new Share(false, List.of(), null); }
    }

    /** source: "폰"(부모님 폰이 보냄) · "예시"(시연용 지어낸 동선) */
    public record Point(double lat, double lng, Double accuracy, LocalDateTime at, String source) {}

    public record Member(long id, String name, String relation, boolean canSee) {}

    /** 부모님 앱 설정 화면용 */
    public record ShareView(boolean on, List<Member> family, LocalDateTime updatedAt) {}

    /** 자녀 앱 지도용. visible=false 면 위치는 비어 있고 message 로 이유를 알린다 */
    public record MapView(boolean shared, boolean visible, String message, String seniorName,
                          Double homeLat, Double homeLng, Point last, List<Point> trail, List<String> viewerNames,
                          UsualRange.Range usual) {}

    /** dayKm: 날짜별로 집에서 떨어진 거리(km)만. 좌표는 없다 */
    public record Saved(Map<Long, Share> shares, Map<Long, List<Point>> trails, Map<Long, Map<java.time.LocalDate, List<Double>>> dayKm) {}

    /** 이탈 감지 (예방 에이전트·돌봄이 받는다). level: WATCH 가족에게 알림 · HIGH 실종 대응 먼저 */
    public record WanderEvent(long seniorId, String level, double km, double usualKm, String reason, String basis) {}

    /** 시연 가구처럼 지어낸 기록으로 평소 범위를 계산한 경우 (화면에 '시연 예시 기록'이라고 붙인다) */
    private final Set<Long> demoHistory = ConcurrentHashMap.newKeySet();
    static final int KEEP_DAYS = 7;
    private final Map<Long, Map<java.time.LocalDate, List<Double>>> dayKm = new ConcurrentHashMap<>();
    private final Map<Long, LocalDateTime> lastWatch = new ConcurrentHashMap<>(), lastHigh = new ConcurrentHashMap<>();
    @Autowired(required = false) private org.springframework.context.ApplicationEventPublisher events;

    private final Profiles profiles;
    private final Map<Long, Share> shares = new ConcurrentHashMap<>();
    private final Map<Long, Deque<Point>> trails = new ConcurrentHashMap<>();
    @Autowired(required = false) private StateStore store;

    public LocationService(Profiles profiles) {
        this.profiles = profiles;
        seedDemo();
    }

    // ---------- 동의 ----------

    public Share share(long seniorId) { return shares.getOrDefault(seniorId, Share.off()); }

    public ShareView shareView(long seniorId) {
        Share s = share(seniorId);
        List<Member> fam = profiles.family(seniorId).stream().filter(Objects::nonNull)
                .map(g -> new Member(g.id(), g.name(), g.relation(), s.on() && s.viewers().contains(g.id()))).toList();
        return new ShareView(s.on(), fam, s.updatedAt());
    }

    /** viewers 가 null 이면: 처음 켤 때는 자녀 모두, 이미 켜져 있으면 그대로 */
    public ShareView saveShare(long seniorId, boolean on, List<Long> viewers) {
        Set<Long> family = familyIds(seniorId);
        Share old = share(seniorId);
        List<Long> v;
        if (!on) v = List.of();
        else if (viewers != null) {
            for (Long id : viewers) if (!family.contains(id)) throw new CareException("이 가족의 자녀가 아니에요: " + id);
            v = List.copyOf(new LinkedHashSet<>(viewers));
        } else v = old.on() ? old.viewers() : List.copyOf(family);
        shares.put(seniorId, new Share(on, v, LocalDateTime.now()));
        if (!on) { trails.remove(seniorId); dayKm.remove(seniorId); demoHistory.remove(seniorId); } // 동의를 거두면 쌓인 위치와 거리 기록을 지운다
        changed();
        return shareView(seniorId);
    }

    private com.meonjeobom.incident.LifeSignals signals;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSignals(com.meonjeobom.incident.LifeSignals signals) { this.signals = signals; }

    // ---------- 위치 받기 ----------

    public Point report(long seniorId, double lat, double lng, Double accuracy) {
        if (!share(seniorId).on()) throw new CareException("어머님이 위치 공유에 동의하지 않으셨어요");
        if (lat < -90 || lat > 90 || lng < -180 || lng > 180) throw new CareException("위치 값이 이상해요");
        Point p = new Point(lat, lng, accuracy, LocalDateTime.now(), "폰");
        if (signals != null) signals.saw(seniorId, "위치 공유 갱신");
        add(seniorId, p, null);
        return p;
    }

    /** 위치 하나를 쌓고 평소 범위와 견준다. night 가 null 이면 시계로 (21시~6시) */
    private UsualRange.Check add(long seniorId, Point p, Boolean night) {
        Deque<Point> d = trails.computeIfAbsent(seniorId, k -> new ArrayDeque<>());
        synchronized (d) {
            d.addLast(p);
            prune(d);
        }
        UsualRange.Check c = check(seniorId, p, night == null ? (p.at().getHour() >= 21 || p.at().getHour() < 6) : night);
        changed();
        return c;
    }

    // ---------- 평소 범위와 이탈 감지 (규칙, 예측 AI 아님) ----------

    /** 평소 범위: 지난 날들의 거리 + 오늘 30분 전까지의 위치 (지금 나가 있는 길은 빼야 범위가 같이 넓어지지 않는다) */
    public UsualRange.Range usual(long seniorId) {
        SeniorInfo info = profiles.senior(seniorId);
        if (info.lat() == null) return UsualRange.of(List.of(), 0);
        java.time.LocalDate today = java.time.LocalDate.now();
        List<Double> past = new ArrayList<>();
        Set<java.time.LocalDate> days = new HashSet<>();
        dayKm.getOrDefault(seniorId, Map.of()).forEach((day, l) -> { if (day.isBefore(today)) { past.addAll(l); days.add(day); } });
        LocalDateTime cut = LocalDateTime.now().minusMinutes(30);
        for (Point p : trail(seniorId))
            if (p.at().isBefore(cut)) { past.add(UsualRange.km(info.lat(), info.lng(), p.lat(), p.lng())); days.add(p.at().toLocalDate()); }
        UsualRange.Range r = UsualRange.of(past, days.size());
        return demoHistory.contains(seniorId) ? new UsualRange.Range(r.km(), r.basis() + " · 시연 예시 기록", r.days(), r.points()) : r;
    }

    private UsualRange.Check check(long seniorId, Point p, boolean night) {
        SeniorInfo info = profiles.senior(seniorId);
        if (info.lat() == null) return new UsualRange.Check(null, 0, 0, null);
        double km = UsualRange.km(info.lat(), info.lng(), p.lat(), p.lng());
        // 날짜별 거리만 7일 (하루 300개까지)
        var byDay = dayKm.computeIfAbsent(seniorId, k -> new ConcurrentHashMap<>());
        List<Double> today = byDay.computeIfAbsent(p.at().toLocalDate(), k -> Collections.synchronizedList(new ArrayList<>()));
        if (today.size() < 300) today.add(UsualRange.round(km));
        byDay.keySet().removeIf(day -> day.isBefore(java.time.LocalDate.now().minusDays(KEEP_DAYS)));

        UsualRange.Range r = usual(seniorId);
        List<Point> t = trail(seniorId);
        List<Double> last = t.subList(Math.max(0, t.size() - 3), t.size()).stream().map(x -> UsualRange.km(info.lat(), info.lng(), x.lat(), x.lng())).toList();
        UsualRange.Check c = UsualRange.check(r, last, night);
        if (c.level() == null || events == null) return c;
        Map<Long, LocalDateTime> gate = "HIGH".equals(c.level()) ? lastHigh : lastWatch;
        LocalDateTime prev = gate.get(seniorId);
        if (prev != null && prev.isAfter(LocalDateTime.now().minusMinutes(30))) return c; // 30분에 한 번만
        gate.put(seniorId, LocalDateTime.now());
        events.publishEvent(new WanderEvent(seniorId, c.level(), c.km(), c.usualKm(), c.reason(), r.basis()));
        return c;
    }

    /**
     * 시연: 시연 가구 어머님이 집에서 북동쪽으로 걸어 나가는 위치를 넣는다 ("예시" 동선, 실제 위치 아님).
     * 낮: 0.3 → 0.7 → 1.0 → 1.3km (계속 멀어짐 → 가족 알림) · 밤: 0.3 → 0.7 → 0.9km (밤에 범위 밖 → 실종 대응 먼저)
     */
    public List<UsualRange.Check> demoWander(boolean night) {
        long id = profiles.demoSeniorId();
        SeniorInfo info = profiles.senior(id);
        if (!share(id).on() || info.lat() == null) throw new CareException("시연 가구의 위치 공유가 꺼져 있어요");
        double[] steps = night ? new double[]{0.3, 0.7, 0.9} : new double[]{0.3, 0.7, 1.0, 1.3};
        List<UsualRange.Check> out = new ArrayList<>();
        for (double km : steps) {
            double dLat = km / 111.0 * Math.cos(Math.toRadians(45)), dLng = km / (111.0 * Math.cos(Math.toRadians(info.lat()))) * Math.sin(Math.toRadians(45));
            out.add(add(id, new Point(info.lat() + dLat, info.lng() + dLng, 15.0, LocalDateTime.now(), "예시"), night));
        }
        return out;
    }

    // ---------- 보기 ----------

    public MapView view(long seniorId, long guardianId) {
        Share s = share(seniorId);
        SeniorInfo info = profiles.senior(seniorId);
        if (!familyIds(seniorId).contains(guardianId))
            throw new CareException("이 가족의 정보가 아니에요");
        List<String> names = viewerNames(seniorId, s);
        if (!s.on()) return new MapView(false, false, "어머님이 위치 공유를 켜지 않으셨어요", info.name(), null, null, null, List.of(), names, null);
        if (!s.viewers().contains(guardianId))
            return new MapView(true, false, "어머님이 이 자녀에게는 위치를 보여 주지 않기로 하셨어요", info.name(), null, null, null, List.of(), names, null);
        List<Point> t = trail(seniorId);
        return new MapView(true, true, t.isEmpty() ? "아직 받은 위치가 없어요" : null, info.name(), info.lat(), info.lng(),
                t.isEmpty() ? null : t.get(t.size() - 1), t, names, usual(seniorId));
    }

    /** 예방 에이전트용: 동의했을 때만 최근 24시간 동선, 아니면 빈 목록 */
    public List<Point> trailIfShared(long seniorId) { return share(seniorId).on() ? trail(seniorId) : List.of(); }

    /** 중재 에이전트용: 위치·수색 브리핑을 받을 자녀 id (부모님이 고른 자녀만) */
    public List<Long> viewers(long seniorId) { Share s = share(seniorId); return s.on() ? s.viewers() : List.of(); }

    /** 부모님 등록 해제·탈퇴 */
    public void forget(long seniorId) {
        shares.remove(seniorId);
        trails.remove(seniorId);
        dayKm.remove(seniorId);
        changed();
    }

    // ---------- 안쪽 ----------

    private List<Point> trail(long seniorId) {
        Deque<Point> d = trails.get(seniorId);
        if (d == null) return List.of();
        synchronized (d) {
            prune(d);
            return List.copyOf(d);
        }
    }

    private static void prune(Deque<Point> d) {
        LocalDateTime cut = LocalDateTime.now().minusHours(KEEP_HOURS);
        while (!d.isEmpty() && (d.size() > MAX_POINTS || d.peekFirst().at().isBefore(cut))) d.pollFirst();
    }

    private Set<Long> familyIds(long seniorId) {
        Set<Long> out = new LinkedHashSet<>();
        for (Guardian g : profiles.family(seniorId)) if (g != null) out.add(g.id());
        return out;
    }

    private List<String> viewerNames(long seniorId, Share s) {
        if (!s.on()) return List.of();
        List<String> out = new ArrayList<>();
        for (Guardian g : profiles.family(seniorId)) if (g != null && s.viewers().contains(g.id())) out.add(g.name());
        return out;
    }

    /** 시연 가구: 공유 켜짐(자녀 모두) + 오늘 오전 지어낸 동선 (집 → 시장 → 공원 → 집 근처) */
    public void seedDemo() {
        long id = profiles.demoSeniorId();
        Set<Long> fam = familyIds(id);
        shares.put(id, new Share(true, List.copyOf(fam), LocalDateTime.now()));
        SeniorInfo info = profiles.senior(id);
        if (info.lat() == null) return;
        double lat = info.lat(), lng = info.lng();
        double[][] steps = { {0, 0}, {0.0012, 0.0006}, {0.0024, 0.0015}, {0.0031, 0.0029}, {0.0027, 0.0043},
                {0.0016, 0.0051}, {0.0004, 0.0047}, {-0.0005, 0.0030}, {-0.0003, 0.0012}, {0.0001, 0.0003} };
        Deque<Point> d = new ArrayDeque<>();
        LocalDateTime start = LocalDateTime.now().minusMinutes(10L * steps.length);
        for (int i = 0; i < steps.length; i++)
            d.addLast(new Point(lat + steps[i][0], lng + steps[i][1], 20.0, start.plusMinutes(10L * i), "예시"));
        trails.put(id, d);
        // 지난 6일 '집에서 떨어진 거리' 예시 기록 (시장·공원 정도, 0.5km 안). 평소 범위 계산이 기본값이 아니라 기록으로 되게
        Map<java.time.LocalDate, List<Double>> past = new ConcurrentHashMap<>();
        for (int day = 1; day <= 6; day++) {
            List<Double> l = Collections.synchronizedList(new ArrayList<>());
            for (int i = 0; i < 30; i++) l.add(UsualRange.round(0.05 + 0.4 * ((i * 7 + day * 3) % 30) / 30.0));
            past.put(java.time.LocalDate.now().minusDays(day), l);
        }
        dayKm.put(id, past);
        demoHistory.add(id);
        lastWatch.remove(id);
        lastHigh.remove(id);
    }



    private void changed() {
        if (store == null) return;
        store.mark("location", () -> {
            Map<Long, List<Point>> t = new HashMap<>();
            trails.forEach((k, d) -> { synchronized (d) { t.put(k, List.copyOf(d)); } });
            Map<Long, Map<java.time.LocalDate, List<Double>>> k = new HashMap<>();
            dayKm.forEach((id, m) -> { Map<java.time.LocalDate, List<Double>> c = new HashMap<>(); m.forEach((day, l) -> c.put(day, List.copyOf(l))); k.put(id, c); });
            return new Saved(Map.copyOf(shares), t, k);
        });
    }

    @EventListener(ApplicationReadyEvent.class)
    public void restore() {
        if (store == null) return;
        store.load("location").ifPresent(node -> {
            try {
                Saved s = store.json().convertValue(node, Saved.class);
                if (s.shares() != null) shares.putAll(s.shares());
                if (s.trails() != null) s.trails().forEach((k, v) -> trails.put(k, new ArrayDeque<>(v)));
                if (s.dayKm() != null) s.dayKm().forEach((k, v) -> {
                    Map<java.time.LocalDate, List<Double>> m = new ConcurrentHashMap<>();
                    v.forEach((day, l) -> m.put(day, Collections.synchronizedList(new ArrayList<>(l))));
                    dayKm.put(k, m);
                });
            } catch (RuntimeException e) {
                log.warn("저장해 둔 위치 공유를 되살리지 못함: {}", e.toString());
            }
        });
    }
}
