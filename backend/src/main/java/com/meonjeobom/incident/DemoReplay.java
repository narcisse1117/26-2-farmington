package com.meonjeobom.incident;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.IncidentType;
import com.meonjeobom.incident.data.Profiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 시연 재생: resources/demo/{scenario}.json 의 script 를 실제 API와 같은 서비스 호출로 차례대로 실행한다.
 * 화면은 실제 흐름과 똑같이 바뀐다 (가짜 화면이 아니라 사람이 누르는 것을 대신 눌러 주는 것).
 */
@Component
public class DemoReplay {
    private static final Logger log = LoggerFactory.getLogger(DemoReplay.class);
    private final IncidentService incidents;
    private final Profiles profiles;
    private final ObjectMapper json;
    private CallWatchAgent watch;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicLong gen = new java.util.concurrent.atomic.AtomicLong();
    private static final long WAIT_MS = 15 * 60_000; // 직접 누르는 사람을 기다리는 최대 시간

    public DemoReplay(IncidentService incidents, Profiles profiles, ObjectMapper json) {
        this.incidents = incidents;
        this.profiles = profiles;
        this.json = json;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setWatch(CallWatchAgent watch) { this.watch = watch; }

    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<MissingSearch> search;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<com.meonjeobom.care.CareService> care;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<IsolationWatch> isoWatch;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.beans.factory.ObjectProvider<LifeSignals> signals;

    /** 시연 처음 상태: 모의 위기정보 · 안부 주의 · 생활 신호를 지운다 (다른 사고 시연에 '위기정보'가 섞이지 않게) */
    public void clearDemoState() {
        long sid = profiles.demoSeniorId();
        var c = care.getIfAvailable();
        try { if (c != null && !c.household(sid).crisis().isEmpty()) c.demoCrisis(sid, java.util.List.of()); } catch (RuntimeException ignored) { }
        var w = isoWatch.getIfAvailable(); if (w != null) w.reset();
        var s = signals.getIfAvailable(); if (s != null) s.reset();
    }

    /** speed: 대본의 1초를 몇 배 빠르게 (0 이면 기다리지 않고 끝까지). until: 이 초까지만 재생 (null 이면 끝까지) */
    public void start(String scenario, double speed, Integer until) { start(scenario, speed, until, null); }

    /** manual: 이 가족(시연폰 주인, 예: 민지 101)의 행동은 건너뛰고 앱에서 직접 누르게 한다.
     *  다른 가족의 행동은 그 앞 단계(병원 선택·퇴원 통보 등)가 될 때까지 기다렸다가 한다. 투표는 직접 하는 사람 몫 */
    public void start(String scenario, double speed, Integer until, Long manual) {
        JsonNode script = load(scenario).path("script");
        long my = gen.incrementAndGet(); // 새 재생이 시작되면 앞 재생(기다리는 중이어도)은 멈춘다
        incidents.reset();
        // 화면에서 에이전트가 차례로 켜지는 게 보이게: 대본을 실제 속도에 가깝게 틀 때만 단계마다 잠깐 머문다
        if (speed > 0) incidents.stepDelay(Math.round(Math.min(1200, 4000 / Math.max(1, speed))));
        pool.submit(() -> {
            try { play(script, speed, until, manual, my); } catch (RuntimeException e) { log.warn("시연 재생 중단: {}", e.toString()); }
            finally { incidents.stepDelayReset(); }
        });
    }

    /** 돌고 있는 재생을 멈춘다 (대시보드 '사고 초기화'). 안 멈추면 남은 대본이 새 사고에 섞여 들어간다 */
    public void stop() {
        gen.incrementAndGet();
        incidents.stepDelayReset();
    }

    /** 테스트용: 같은 대본을 기다림 없이 끝까지 */
    public IncidentView runNow(String scenario) { return runNow(scenario, null); }

    /** 테스트용: 대본의 until 초까지만 */
    public IncidentView runNow(String scenario, Integer until) {
        incidents.reset();
        play(load(scenario).path("script"), 0, until, null, gen.get());
        return incidents.openView(profiles.demoSeniorId()).orElseThrow();
    }

    private JsonNode load(String scenario) {
        if (!scenario.matches("[a-z]+")) throw new CareException("없는 시연: " + scenario);
        try (InputStream in = DemoReplay.class.getResourceAsStream("/demo/" + scenario + ".json")) {
            if (in == null) throw new CareException("없는 시연: " + scenario);
            return json.readTree(in);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }

    private void play(JsonNode script, double speed, Integer until, Long manual, long my) {
        long sid = profiles.demoSeniorId();
        int last = 0;
        for (JsonNode s : script) {
            if (gen.get() != my) return;
            int at = s.path("at").asInt();
            if (until != null && at > until) break;
            if (speed > 0) sleep((long) ((at - last) * 1000 / speed));
            if (gen.get() != my) return;   // 기다리는 사이에 초기화·새 재생이 들어왔으면 이 단계는 하지 않는다
            last = at;
            long by = s.path("by").asLong();
            String what = s.path("do").asText();
            if (manual != null && (by == manual || "VOTE".equals(what))) continue; // 직접 누를 몫
            if (manual == null) { act(s, sid, by); continue; }
            // 앞 단계를 사람이 아직 안 눌렀으면 될 때까지 기다렸다가 한다
            long until2 = System.currentTimeMillis() + WAIT_MS;
            while (gen.get() == my) {
                try { ready(what, sid); act(s, sid, by); break; }
                catch (RuntimeException e) {
                    if (System.currentTimeMillis() > until2) { log.info("시연: 기다리다 건너뜀 {} ({})", what, e.getMessage()); break; }
                    sleep(2000);
                }
            }
        }
        incidents.openOf(sid).ifPresent(i -> incidents.await(i.id));
    }

    /** 직접 누르는 시연에서 순서를 지키려고: 간병 기여는 가족 결정이 난 뒤에 */
    private void ready(String what, long sid) {
        if (!"CONTRIBUTION".equals(what)) return;
        var v = incidents.openView(sid).orElseThrow(() -> new CareException("사고 없음"));
        if (v.decisions().stream().noneMatch(d -> "DECIDED".equals(d.state()))) throw new CareException("아직 결정 전");
    }

    private void act(JsonNode s, long sid, long by) {
        Long id = incidents.openOf(sid).map(i -> i.id).orElse(null);
        // 종류 바꾸기는 기다리지 않는다: 실제 앱처럼 앞 종류의 에이전트가 도는 중에 바꾸면 남은 단계를 멈추고 새 순서로 (기다리면 중재까지 다 돈 뒤 처음부터 다시 도는 것처럼 보임)
        if (id != null && !"OPEN_INCIDENT".equals(s.path("do").asText())) incidents.await(id);
        switch (s.path("do").asText()) {
            case "SOS" -> incidents.openFromSos(sid);
            case "CALL" -> { if (watch != null) watch.hearDemoCall(sid, s.path("text").asText()); }   // 통화 기록에도 남김
            case "OPEN_INCIDENT" -> {
                IncidentType type = IncidentType.valueOf(s.path("type").asText());
                if (id == null) incidents.open(sid, by, type, s.path("note").asText(""), null);
                else incidents.changeType(id, by, type);
            }
            case "PICK_HOSPITAL" -> {
                var first = incidents.view(id).first();
                if (first != null && !first.items().isEmpty()) incidents.chooseFirst(id, by, first.items().get(0).name());
            }
            case "ROLE_ACCEPT" -> incidents.acceptRole(id, roleId(id, s), by);
            case "REACHED" -> incidents.reached(id, by);   // 심리고립: 연락 사다리에서 이 가족이 어머님과 연락이 닿음
            case "FOUND" -> incidents.found(id, by, s.path("hurt").asBoolean(false));   // 실종: 찾았어요 → 예방 에이전트
            case "SEARCH_MOVE" -> { var m = search.getIfAvailable(); if (m != null) m.demoMove(); }   // 실종: 형제 수색 한 걸음 (공유 시작 → 한 곳씩 찾아봄 → 브리핑)
            case "CRISIS" -> {   // 심리고립 예방: 모의 위기정보 (실제 데이터 아님) · 안부전화 확인 건도 처음 상태로 (남아 있으면 무응답이 와도 새로 열리지 않음)
                var c = care.getIfAvailable();
                if (c != null) c.reset();
                java.util.List<String> sig = new java.util.ArrayList<>();
                s.path("signals").forEach(x -> sig.add(x.asText()));
                if (c != null) c.demoCrisis(sid, sig);
            }
            case "QUIET" -> { var w = isoWatch.getIfAvailable(); if (w != null) w.demoQuiet(s.path("hours").asInt(73)); }   // 생활 신호가 끊긴 것처럼 → 안부 주의
            case "NO_ANSWER" -> { var c = care.getIfAvailable(); if (c != null) c.callResult(sid, false, null, null, null); }   // 안부전화 무응답 → 서버가 심리고립을 연다
            case "MESSAGE" -> incidents.say(id, by, s.path("text").asText());
            case "ROLE_DECLINE" -> {
                incidents.declineRole(id, roleId(id, s), by, s.path("reason").asText(null));
                incidents.awaitMediator(id); // 중재 AI 판단이 화면에 바뀌는 걸 보여 주고 다음으로
            }
            case "ROLE_DONE" -> incidents.doneRole(id, roleId(id, s), by);
            case "DISCHARGE" -> incidents.discharge(id, by, LocalDate.now().plusDays(Long.parseLong(s.path("date").asText("+4d").replaceAll("[^0-9]", ""))));
            case "VOTE" -> {
                // 한 명만 투표해도 정해지는 시연 설정이면 뒤 사람 투표는 건너뛴다
                var d = incidents.view(id).decisions().get(0);
                if (!"DECIDED".equals(d.state())) incidents.vote(id, d.decisionId(), by, s.path("option").asText());
            }
            case "CONTRIBUTION" -> incidents.contribute(id, by, s.path("kind").asText(), s.has("days") ? s.get("days").asInt() : null,
                    s.has("amount") ? s.get("amount").asLong() : null);
            case "SPLIT_REQUEST" -> incidents.requestSplit(id, by, s.path("method").asText(null));
            case "SPLIT_AGREE" -> incidents.agreeSplit(id, by);
            default -> log.warn("모르는 대본 동작: {}", s.path("do").asText());
        }
    }

    /** 대본의 role 은 역할 카드 순서 (1부터) */
    private long roleId(long incidentId, JsonNode s) { return incidents.view(incidentId).roles().get(s.path("role").asInt() - 1).roleId(); }

    private static void sleep(long ms) {
        if (ms <= 0) return;
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
