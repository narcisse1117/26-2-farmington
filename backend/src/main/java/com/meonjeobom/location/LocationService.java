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
                          Double homeLat, Double homeLng, Point last, List<Point> trail, List<String> viewerNames) {}

    public record Saved(Map<Long, Share> shares, Map<Long, List<Point>> trails) {}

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
        if (!on) trails.remove(seniorId); // 동의를 거두면 쌓인 위치를 지운다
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
        Deque<Point> d = trails.computeIfAbsent(seniorId, k -> new ArrayDeque<>());
        synchronized (d) {
            d.addLast(p);
            prune(d);
        }
        changed();
        return p;
    }

    // ---------- 보기 ----------

    public MapView view(long seniorId, long guardianId) {
        Share s = share(seniorId);
        SeniorInfo info = profiles.senior(seniorId);
        if (!familyIds(seniorId).contains(guardianId))
            throw new CareException("이 가족의 정보가 아니에요");
        List<String> names = viewerNames(seniorId, s);
        if (!s.on()) return new MapView(false, false, "어머님이 위치 공유를 켜지 않으셨어요", info.name(), null, null, null, List.of(), names);
        if (!s.viewers().contains(guardianId))
            return new MapView(true, false, "어머님이 이 자녀에게는 위치를 보여 주지 않기로 하셨어요", info.name(), null, null, null, List.of(), names);
        List<Point> t = trail(seniorId);
        return new MapView(true, true, t.isEmpty() ? "아직 받은 위치가 없어요" : null, info.name(), info.lat(), info.lng(),
                t.isEmpty() ? null : t.get(t.size() - 1), t, names);
    }

    /** 예방 에이전트용: 동의했을 때만 최근 24시간 동선, 아니면 빈 목록 */
    public List<Point> trailIfShared(long seniorId) { return share(seniorId).on() ? trail(seniorId) : List.of(); }

    /** 중재 에이전트용: 위치·수색 브리핑을 받을 자녀 id (부모님이 고른 자녀만) */
    public List<Long> viewers(long seniorId) { Share s = share(seniorId); return s.on() ? s.viewers() : List.of(); }

    /** 부모님 등록 해제·탈퇴 */
    public void forget(long seniorId) {
        shares.remove(seniorId);
        trails.remove(seniorId);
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
    }

    private void changed() {
        if (store == null) return;
        store.mark("location", () -> {
            Map<Long, List<Point>> t = new HashMap<>();
            trails.forEach((k, d) -> { synchronized (d) { t.put(k, List.copyOf(d)); } });
            return new Saved(Map.copyOf(shares), t);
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
            } catch (RuntimeException e) {
                log.warn("저장해 둔 위치 공유를 되살리지 못함: {}", e.toString());
            }
        });
    }
}
