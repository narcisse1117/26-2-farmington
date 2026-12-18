package com.meonjeobom.incident;

import com.meonjeobom.care.CareService;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.GeoData;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.incident.engine.Tool.Result;
import com.meonjeobom.push.Notifier;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 심리고립 예방 (계획서 표 8 ⑤ "위기 가구 탐지 공공데이터 연계로 고립 징후 선제적 포착").
 *
 * 정부의 위기가구 발굴(단전·체납 같은 개인 정보)은 지자체 권한이라 쓰지 않는다 (시연용 모의 위기정보만).
 * 대신 두 가지를 합친다:
 *   1) 동네 위험도: 행정동별 65세+ 1인가구 중 '외출·소통이 모두 적은 집단' 비율 (서울 시민생활데이터) → 서울 안 순위
 *   2) 생활 신호: 봄이 대화 · 안부전화 통화 · '괜찮아요' · 위치 공유가 마지막으로 온 뒤 지난 시간 (내용은 보지 않음)
 * 기본은 3일(72시간) 신호가 없으면 가족에게 "안부 주의"를 먼저 보낸다 (사고는 열지 않음).
 * 동네 위험이 높으면 2일, 위기정보가 있으면 하루 더 앞당긴다 (최소 1일). 숫자는 코드가 정하고 설명만 문장으로.
 * 관제에는 동 이름·단계·이유 종류만 (어르신 이름·위치 좌표 없음).
 */
@Service
public class IsolationWatch {

    public enum Level { HIGH, MID, LOW }
    public record DongRisk(String gu, String dong, Integer alone, Integer solo65, Integer iso65, double isoShare, int topPct, Level level, String text) {}
    public record Check(long seniorId, DongRisk dong, Long quietHours, int limitHours, List<String> crisis, boolean watch, List<String> reasons,
                        String message, String sentAt) {}
    public record OpsRow(String gu, String dong, Level dongLevel, boolean watch, int limitHours, Long quietHours, boolean crisis, String sentAt) {}

    static final int BASE_HOURS = 72;
    private static final String SOURCE = "서울 시민생활데이터 1인가구 관심집단 (2025.12, 행정동·65세 이상) · 독거노인 현황 (서울 열린데이터광장)";

    private final GeoData geo;
    private final Profiles profiles;
    private final LifeSignals signals;
    @Autowired private ObjectProvider<IncidentService> incidentsRef;
    @Autowired(required = false) private CareService care;
    @Autowired(required = false) private Notifier notifier;

    private final Map<Long, Check> latest = new ConcurrentHashMap<>();
    private final Map<Long, LocalDate> sentOn = new ConcurrentHashMap<>();
    private volatile List<double[]> shares;
    /** 시연: 버튼을 누른 시각. 10분 동안은 시연용 자동 위치 갱신을 생활 신호로 보지 않는다 (누르자마자 풀리지 않게) */
    private final Map<Long, LocalDateTime> demoAt = new ConcurrentHashMap<>();   // 서울 동들의 비율 (순위 계산용)

    public IsolationWatch(GeoData geo, Profiles profiles, LifeSignals signals) { this.geo = geo; this.profiles = profiles; this.signals = signals; }

    // ---------- 동네 위험도 ----------

    /** 좌표가 속한 행정동의 위험도 (못 찾으면 null) */
    public DongRisk dongRisk(Double lat, Double lng) {
        if (lat == null || lng == null) return null;
        for (JsonNode f : geo.file("dong").path("features")) {
            if (!inside(f.path("geometry").path("coordinates"), lng, lat)) continue;
            JsonNode p = f.path("properties");
            Integer alone = intOrNull(p.path("alone")), solo = intOrNull(p.path("solo65")), iso = intOrNull(p.path("iso65"));
            if (solo == null || iso == null || solo == 0) return null;
            double share = (double) iso / solo;
            int top = topPct(share);
            Level level = top <= 30 ? Level.HIGH : top <= 60 ? Level.MID : Level.LOW;
            String text = p.path("dong").asText() + " · 혼자 사시는 65세 이상 중 외출·연락이 모두 적은 분 " + Math.round(share * 100) + "% · 서울 " + shares().size() + "개 동 중 상위 " + top + "%"
                    + (alone == null ? "" : " · 독거노인 " + alone + "명");
            return new DongRisk(p.path("gu").asText(), p.path("dong").asText(), alone, solo, iso, Math.round(share * 1000) / 1000.0, top, level, text);
        }
        return null;
    }

    private int topPct(double share) {
        List<double[]> all = shares();
        long higher = all.stream().filter(s -> s[0] > share).count();
        return (int) Math.max(1, Math.ceil(100.0 * (higher + 1) / all.size()));
    }

    private List<double[]> shares() {
        if (shares == null) {
            List<double[]> out = new ArrayList<>();
            for (JsonNode f : geo.file("dong").path("features")) {
                JsonNode p = f.path("properties");
                if (p.path("solo65").asInt(0) > 0 && p.hasNonNull("iso65")) out.add(new double[]{p.path("iso65").asDouble() / p.path("solo65").asDouble()});
            }
            shares = out;
        }
        return shares;
    }

    /** MultiPolygon [[[ [lng,lat], ... ]]] 의 바깥 고리 안에 있는지 (ray casting) */
    static boolean inside(JsonNode multi, double x, double y) {
        for (JsonNode poly : multi) {
            JsonNode ring = poly.path(0);
            boolean in = false;
            for (int i = 0, j = ring.size() - 1; i < ring.size(); j = i++) {
                double xi = ring.get(i).get(0).asDouble(), yi = ring.get(i).get(1).asDouble();
                double xj = ring.get(j).get(0).asDouble(), yj = ring.get(j).get(1).asDouble();
                if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) in = !in;
            }
            if (in) return true;
        }
        return false;
    }

    // ---------- 생활 신호와 합치기 ----------

    /** 기준 시간: 기본 72시간 · 동네 위험 높음 −24 · 위기정보 있음 −24 · 최소 24 */
    static int limitHours(DongRisk dong, List<String> crisis) {
        int h = BASE_HOURS;
        if (dong != null && dong.level() == Level.HIGH) h -= 24;
        if (crisis != null && !crisis.isEmpty()) h -= 24;
        return Math.max(24, h);
    }

    public Check check(long seniorId) {
        SeniorInfo s = profiles.senior(seniorId);
        DongRisk dong = dongRisk(s.lat(), s.lng());
        List<String> crisis = signals.crisis(seniorId);
        int limit = limitHours(dong, crisis);
        LocalDateTime demo = demoAt.get(seniorId);
        boolean demoOn = demo != null && demo.plusMinutes(10).isAfter(LocalDateTime.now());
        List<LifeSignals.Seen> seen = signals.recent(seniorId, Duration.ofDays(14)).stream()
                .filter(x -> !(demoOn && x.what().startsWith("위치 공유"))).toList();
        Long quiet = seen.isEmpty() ? null : Duration.between(seen.get(0).at(), LocalDateTime.now()).toHours();
        boolean watch = quiet != null && quiet >= limit;
        List<String> reasons = new ArrayList<>();
        if (quiet != null) reasons.add(watch ? "생활 신호가 " + days(quiet) + " 끊김 (마지막: " + seen.get(0).what() + ")"
                : "마지막 생활 신호 · " + seen.get(0).what() + " " + (quiet < 1 ? "방금" : days(quiet) + " 전"));
        if (dong != null && dong.level() == Level.HIGH) reasons.add("동네: 외출·연락이 적은 어르신이 많은 편 (서울 상위 " + dong.topPct() + "%) → 기준 하루 앞당김");
        if (!crisis.isEmpty()) reasons.add("위기정보 " + crisis.size() + "종 (시연용 모의 값) → 기준 하루 앞당김");
        String msg = watch ? s.name() + " · 안부 주의 · " + days(quiet) + "째 봄이 대화·안부전화·'괜찮아요'가 없어요 · 오늘 전화 한 통 부탁해요" : null;
        Check prev = latest.get(seniorId);
        Check c = new Check(seniorId, dong, quiet, limit, crisis, watch, reasons, msg, prev == null ? null : prev.sentAt());
        latest.put(seniorId, c);
        return c;
    }

    /** 한 시간마다: 사고가 열려 있지 않은 가구에서 기준을 넘으면 가족에게 하루 한 번 알린다 */
    @Scheduled(initialDelay = 120_000, fixedDelay = 3_600_000)
    public void sweep() {
        if (care == null) return;
        for (long id : care.householdIds()) {
            try { notifyIfNeeded(id, false); } catch (RuntimeException ignored) { /* 등록 안 된 가구 */ }
        }
    }

    Check notifyIfNeeded(long seniorId, boolean force) {
        Check c = check(seniorId);
        if (!c.watch()) return c;
        if (incidentsRef.getObject().openOf(seniorId).isPresent()) return c;   // 이미 대응 중이면 사고 쪽이 알린다
        if (!force && LocalDate.now().equals(sentOn.get(seniorId))) return c;
        sentOn.put(seniorId, LocalDate.now());
        String at = LocalDateTime.now().withNano(0).toString();
        Check sent = new Check(c.seniorId(), c.dong(), c.quietHours(), c.limitHours(), c.crisis(), true, c.reasons(), c.message(), at);
        latest.put(seniorId, sent);
        if (notifier != null) {
            List<Long> fam = profiles.family(seniorId).stream().map(Guardian::id).toList();
            notifier.direct(fam, profiles.senior(seniorId).name() + " · 안부 주의", c.message().substring(c.message().indexOf("안부 주의 · ") + 8),
                    "watch-" + seniorId, Map.of("kind", "WATCH", "seniorId", String.valueOf(seniorId)));
        }
        return sent;
    }

    /** 자녀 앱: 지금 상태 (보낸 적이 없어도 계산해서) */
    public Check status(long seniorId) { return check(seniorId); }

    /** 관제: 이름 없이 동·단계·이유 종류만 */
    public List<OpsRow> forOps() {
        return latest.values().stream().map(c -> new OpsRow(c.dong() == null ? null : c.dong().gu(), c.dong() == null ? null : c.dong().dong(),
                c.dong() == null ? null : c.dong().level(), c.watch(), c.limitHours(), c.quietHours(), !c.crisis().isEmpty(), c.sentAt())).toList();
    }

    /** 시연: 시연 어머님의 생활 신호가 hours 시간 전에 마지막으로 왔던 것처럼 만들고 바로 확인·알림 */
    public Check demoQuiet(int hours) {
        long id = profiles.demoSeniorId();
        signals.forget(id);
        signals.hush(id, Duration.ofMinutes(10));
        demoAt.put(id, LocalDateTime.now());
        signals.saw(id, "말벗 봄이 대화", LocalDateTime.now().minusHours(hours));
        return notifyIfNeeded(id, true);
    }

    public void reset() { latest.clear(); sentOn.clear(); demoAt.clear(); }

    // ---------- 예방 에이전트 도구 (사고 뒤: 다음엔 먼저 알아채기) ----------

    public Result plan(Incident inc) {
        if (inc.type() != IncidentType.ISOLATION) return Result.none();
        DongRisk dong = dongRisk(inc.senior.lat(), inc.senior.lng());
        List<String> crisis = signals.crisis(inc.senior.id());
        int limit = limitHours(dong, crisis);
        List<Finding> f = new ArrayList<>();
        Check before = latest.get(inc.senior.id());
        if (before != null && before.sentAt() != null)   // 표 8 ⑤: 사고가 열리기 전에 예방 에이전트가 먼저 알렸는지
            f.add(new Finding("사고 전에 먼저 알렸어요 · " + before.sentAt().substring(5, 16).replace('T', ' ') + " 가족에게 '안부 주의' (생활 신호 " + days(before.quietHours()) + " 끊김"
                    + (before.crisis().isEmpty() ? "" : " · 위기정보 " + before.crisis().size() + "종") + ")", Source.now("함께이음 안부 주의 기록")));
        if (dong != null) f.add(new Finding("동네 · " + dong.text(), Source.of(SOURCE)));
        f.add(new Finding("먼저 알아채기 · 봄이 대화 · 안부전화 통화 · '괜찮아요' · 위치 공유가 " + days((long) limit) + " 끊기면 사고를 열기 전에 가족에게 '안부 주의'를 보내요"
                + (limit < BASE_HOURS ? " (기본 3일에서 앞당김)" : ""), Source.of("함께이음 안부 주의 규칙 (코드) · 내용은 보지 않고 마지막 시각만")));
        if (!crisis.isEmpty())
            f.add(new Finding("위기정보가 있어 기준을 하루 앞당겼어요 · 실제 위기가구 정보(단전·체납 등)는 지자체 권한이라 시연에선 모의 값", Source.of("시연용 모의 위기정보 (실제 데이터 아님)")));
        f.add(new Finding("이웃 어르신이 걱정될 때 · 보건복지상담센터 ☎129 · 복지위기 알림 앱으로 주민센터에 알릴 수 있어요 (앱은 안내만, 신고는 보내지 않아요)",
                Source.of("보건복지부 복지 위기가구 발굴 안내")));
        return new Result("다음엔 먼저 알아챌게요 · 생활 신호가 " + days((long) limit) + " 끊기면 가족에게 안부 주의", f);
    }

    // ---------- 도움 ----------

    static String days(Long hours) {
        if (hours == null) return "";
        return hours >= 24 ? (hours / 24) + "일" : hours + "시간";
    }

    private static Integer intOrNull(JsonNode n) { return n == null || n.isNull() || n.isMissingNode() ? null : n.asInt(); }
}
