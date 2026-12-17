package com.meonjeobom.care;

import com.meonjeobom.event.SseHub;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 안부 확인 흐름의 규칙을 한곳에 모은 곳. 앱 버튼·AI 전화 결과가 들어오면 상태를 바꾸고
 * SSE로 'change' 이벤트를 보낸다. 대시보드는 이벤트를 받으면 /api/ops/snapshot 을 다시 읽는다.
 *
 * 저장은 메모리 (서버를 다시 켜면 시연 가구로 초기화). 기획이 정해지면 JPA로 옮긴다.
 */
@Service
public class CareService {
    private static final EnumSet<CaseStage> HELPER_STAGES =
            EnumSet.of(CaseStage.HELPER_REQUESTED, CaseStage.HELPER_ACCEPTED, CaseStage.HELPER_ARRIVED);

    private final SseHub sse;
    private final Map<Long, Household> households = new LinkedHashMap<>();
    private final Map<Long, CheckCase> cases = new LinkedHashMap<>();
    private final List<TimelineEntry> log = new ArrayList<>();
    private final AtomicLong caseSeq = new AtomicLong();
    private Weather weather = Weather.none(null, "기상청");

    /** 안부전화 무응답으로 확인 건이 열렸을 때 (v2: 심리고립 사고 건이 같이 열린다) */
    public record NoAnswerEvent(long seniorId) {}
    /** 통화를 받으셨을 때 부모님이 하신 말 (안부전화 에이전트가 위험 신호를 본다) */
    public record CallHeardEvent(long seniorId, String parentSaid, String summary) {}

    private final org.springframework.context.ApplicationEventPublisher events;

    public CareService(SseHub sse) { this(sse, e -> {}); }

    @org.springframework.beans.factory.annotation.Autowired
    public CareService(SseHub sse, org.springframework.context.ApplicationEventPublisher events) {
        this.sse = sse;
        this.events = events;
        load();
    }

    // ---------- 읽기 ----------

    public synchronized Views.Snapshot snapshot() {
        List<Views.HouseholdView> hs = households.values().stream().map(this::view).toList();
        // 119 건 → 위험 점수 높은 순 → 최근 순 (한파 밤에 위험 가구가 맨 위에 뜨게)
        List<Views.CaseView> open = cases.values().stream().filter(CheckCase::isOpen)
                .sorted(Comparator.comparing((CheckCase c) -> c.stage != CaseStage.EMERGENCY)
                        .thenComparing(c -> -risk(households.get(c.getHouseholdId())).score())
                        .thenComparing(Comparator.comparing(CheckCase::getOpenedAt).reversed()))
                .map(this::view).toList();
        List<Views.CaseView> closed = cases.values().stream().filter(c -> !c.isOpen())
                .sorted(Comparator.comparing(CheckCase::getClosedAt).reversed()).limit(20).map(this::view).toList();
        List<TimelineEntry> recent = new ArrayList<>(log.subList(Math.max(0, log.size() - 60), log.size()));
        Collections.reverse(recent);
        return new Views.Snapshot(LocalDateTime.now(), weatherView(), summary(), hs, open, closed, recent);
    }

    public synchronized Views.HouseholdView household(long id) { return view(h(id)); }

    public synchronized List<TimelineEntry> householdLog(long id) {
        h(id);
        List<TimelineEntry> out = new ArrayList<>(log.stream().filter(e -> e.householdId() == id).toList());
        Collections.reverse(out);
        return out;
    }

    public synchronized Views.CaseView caseView(long caseId) { return view(c(caseId)); }

    public synchronized Optional<Views.CaseView> openCaseOf(long householdId) {
        h(householdId);
        return openCase(householdId).map(this::view);
    }

    public synchronized Views.ParentStatusView parentStatus(long id) {
        Household h = h(id);
        return new Views.ParentStatusView(h.getId(), h.getName(), h.state.label, h.updatedAt.toString(),
                h.state.name(), h.lastCall, openCase(id).map(CheckCase::getId).orElse(null));
    }

    /** 당번에게 온 확인 요청 (진행 중인 것만) */
    public synchronized List<Views.CaseView> helperRequests(long helperId) {
        return cases.values().stream().filter(CheckCase::isOpen)
                .filter(c -> households.get(c.getHouseholdId()).getHelper().id() == helperId)
                .filter(c -> HELPER_STAGES.contains(c.stage) || c.stage == CaseStage.EMERGENCY)
                .map(this::view).toList();
    }

    // ---------- 다른 생존 신호 (예방 에이전트가 무응답 때 먼저 본다) ----------

    private com.meonjeobom.incident.LifeSignals signals;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSignals(com.meonjeobom.incident.LifeSignals signals) {
        this.signals = signals;
        signals.crisisFrom(id -> { Household h = households.get(id); return h == null ? List.of() : h.getCrisis(); });
    }

    /** 시연: 이 가구에 모의 위기정보를 넣거나(빈 목록이면) 지운다. 실제 위기가구 정보가 아니다 */
    public synchronized Views.HouseholdView demoCrisis(long id, List<String> signals) {
        Household h = h(id);
        List<String> c = signals == null ? List.of() : signals.stream().filter(s -> s != null && !s.isBlank())
                .map(s -> s.contains("(모의)") ? s.strip() : s.strip() + " (모의)").limit(6).toList();
        h.setCrisis(c);
        add(h, openCase(id).orElse(null), "관제", c.isEmpty() ? "모의 위기정보를 지움" : "모의 위기정보 " + String.join("·", c));
        return done(h);
    }
    private void saw(long id, String what) { if (signals != null) signals.saw(id, what); }

    /** 무응답이어도 이 시간 안에 다른 신호가 있으면 심리고립 대응은 열지 않는다 */
    @org.springframework.beans.factory.annotation.Value("${incident.signal-hours:3}")
    private int signalHours = 3;

    /** 위치 이탈 감지(예방 에이전트)를 가구 기록에도 남긴다 */
    @org.springframework.context.event.EventListener
    public synchronized void onWander(com.meonjeobom.location.LocationService.WanderEvent e) {
        Household h = households.get(e.seniorId());
        if (h == null) return;
        // 가구 기록은 관제에도 보이므로 거리(km)는 빼고 무슨 일인지만
        String what = e.reason() == null ? "평소 범위를 벗어나셨어요" : e.reason().split(" · 집에서")[0];
        add(h, openCase(h.getId()).orElse(null), "예방 에이전트", "위치: " + what + ("HIGH".equals(e.level()) ? " → 실종 대응 먼저" : " → 가족에게 알림"));
        done(h);
    }

    // ---------- AI 안부전화 (서버의 전화 모듈이 통화 결과를 넣음) ----------

    public synchronized Views.HouseholdView callResult(long id, boolean answered, String transcript,
                                                       String summary, List<String> signals) {
        Household h = h(id);
        List<String> sig = signals == null ? List.of() : List.copyOf(signals);
        h.lastCall = new CallRecord(LocalDateTime.now(), answered, summary, sig);
        if (answered) {
            saw(id, "AI 안부전화 통화");
            h.missedCalls = 0;
            h.lastActivity = LocalDateTime.now();
        } else {
            h.missedCalls++;
        }
        Optional<CheckCase> open = openCase(id);

        if (!answered) {
            if (open.isPresent()) {
                add(h, open.get(), "AI 안부전화", "다시 건 안부전화도 받지 않으심");
            } else {
                add(h, null, "AI 안부전화", "안부전화 받지 않으심");
                openNoAnswer(h);
            }
            return done(h);
        }

        add(h, open.orElse(null), "AI 안부전화",
                "통화 완료" + (isBlank(summary) ? "" : " · " + summary));
        events.publishEvent(new CallHeardEvent(id, transcript, summary));
        Optional<String> hit = AccidentRule.match(nz(transcript) + " " + nz(summary));
        if (hit.isPresent()) {
            emergency(h, CaseKind.ACCIDENT, "통화 중 '" + hit.get() + "' → AI 판단 없이 119 요청 먼저");
            return done(h);
        }
        open.filter(c -> c.stage != CaseStage.EMERGENCY).ifPresent(c -> close(h, c, CaseResult.CALL_OK));
        if (!sig.isEmpty()) {
            h.state = HouseholdState.CONCERN;
            add(h, null, "규칙", "이상 신호(" + String.join(", ", sig) + ") → 자녀에게 '살펴볼 점' 알림");
        } else if (openCase(id).isEmpty()) {
            h.state = HouseholdState.NORMAL;
        }
        return done(h);
    }

    // ---------- 부모님 앱 ----------

    public synchronized Views.HouseholdView parentOk(long id) {
        return parentSays(id, "'저 괜찮아요'", CaseResult.PARENT_OK, HouseholdState.NORMAL);
    }

    public synchronized Views.HouseholdView parentOuting(long id) {
        return parentSays(id, "'오늘 외출해요'", CaseResult.PARENT_OUTING, HouseholdState.OUTING);
    }

    private Views.HouseholdView parentSays(long id, String what, CaseResult result, HouseholdState state) {
        Household h = h(id);
        h.lastActivity = LocalDateTime.now();
        h.missedCalls = 0;
        saw(id, "부모님 앱 " + what);
        Optional<CheckCase> open = openCase(id);
        add(h, open.orElse(null), "부모님 앱", what);
        if (open.isPresent() && open.get().stage == CaseStage.EMERGENCY) {
            add(h, open.get(), "규칙", "119 요청 건은 관제가 마감할 때까지 유지");
        } else {
            open.ifPresent(c -> {
                if (HELPER_STAGES.contains(c.stage)) add(h, c, "규칙", "당번에게 '확인 끝, 안 가셔도 돼요' 알림");
                close(h, c, result);
            });
            h.state = state;
        }
        return done(h);
    }

    public synchronized Views.HouseholdView parentSos(long id) {
        Household h = h(id);
        h.lastActivity = LocalDateTime.now();
        add(h, openCase(id).orElse(null), "부모님 앱", "'도와주세요' (5초 취소 시간 지남)");
        emergency(h, CaseKind.SOS, "'도와주세요' → AI 판단 없이 119 요청 먼저");
        return done(h);
    }

    // ---------- 자녀 앱 ----------

    public synchronized Views.CaseView familyAnswer(long caseId, long guardianId, FamilyAnswer answer) {
        CheckCase c = openOnly(caseId);
        Household h = households.get(c.getHouseholdId());
        Person g = h.guardian(guardianId);
        if (c.stage == CaseStage.EMERGENCY) throw new CareException("119 요청 건은 자녀 버튼으로 바꾸지 않음");
        String who = "자녀 앱 · " + g.name();

        switch (answer) {
            case NOTIFIED -> throw new CareException("NOTIFIED는 서버가 정하는 값");
            case TRYING -> {
                requireStage(c, CaseStage.FAMILY);
                if (c.tryingGuardianId != null && c.tryingGuardianId != guardianId) {
                    throw new CareException(h.guardian(c.tryingGuardianId).name() + " 님이 이미 확인 중");
                }
                c.tryingGuardianId = guardianId;
                c.family.put(guardianId, answer);
                add(h, c, who, "'직접 걸어 볼게요' → 다른 가족 화면에 '" + g.name() + " 님이 확인 중'");
            }
            case REACHED, OUTING -> {
                c.family.put(guardianId, answer);
                add(h, c, who, answer == FamilyAnswer.REACHED ? "부모님과 통화 완료" : "'외출·외박 중이세요'");
                if (HELPER_STAGES.contains(c.stage)) add(h, c, "규칙", "당번에게 '확인 끝, 안 가셔도 돼요' 알림");
                close(h, c, answer == FamilyAnswer.REACHED ? CaseResult.FAMILY_REACHED : CaseResult.FAMILY_OUTING);
                h.state = answer == FamilyAnswer.REACHED ? HouseholdState.NORMAL : HouseholdState.OUTING;
            }
            case NOT_REACHED, CANT -> {
                requireStage(c, CaseStage.FAMILY);
                c.family.put(guardianId, answer);
                if (Objects.equals(c.tryingGuardianId, guardianId)) c.tryingGuardianId = null;
                add(h, c, who, answer == FamilyAnswer.CANT ? "'지금 못 해요'" : "직접 걸었지만 안 받으심");
                if (c.family.values().stream().allMatch(FamilyAnswer::gaveUp)) toHelper(h, c, "가족 모두 연락 못 함");
            }
        }
        return doneCase(h, c);
    }

    // ---------- 당번 앱 ----------

    public synchronized Views.CaseView helperAccept(long caseId, long helperId) {
        CheckCase c = helperCase(caseId, helperId);
        requireStage(c, CaseStage.HELPER_REQUESTED);
        Household h = households.get(c.getHouseholdId());
        c.stage = CaseStage.HELPER_ACCEPTED;
        c.helperDeclined = false;
        add(h, c, helperActor(h), "확인 요청 수락 · 가는 중");
        add(h, c, "규칙", "자녀에게 '당번이 확인하러 가는 중' 알림");
        return doneCase(h, c);
    }

    public synchronized Views.CaseView helperDecline(long caseId, long helperId) {
        CheckCase c = helperCase(caseId, helperId);
        requireStage(c, CaseStage.HELPER_REQUESTED);
        Household h = households.get(c.getHouseholdId());
        c.helperDeclined = true;
        add(h, c, helperActor(h), "'지금 못 가요'");
        add(h, c, "규칙", "갈 사람이 없음 → 관제가 직접 연락 필요");
        return doneCase(h, c);
    }

    public synchronized Views.CaseView helperArrive(long caseId, long helperId) {
        CheckCase c = helperCase(caseId, helperId);
        requireStage(c, CaseStage.HELPER_ACCEPTED);
        Household h = households.get(c.getHouseholdId());
        c.stage = CaseStage.HELPER_ARRIVED;
        add(h, c, helperActor(h), "도착했어요");
        return doneCase(h, c);
    }

    /** 확인 결과: OK(괜찮으세요) / ABSENT(안 계세요) / NEED_HELP(도움 필요) */
    public synchronized Views.CaseView helperResult(long caseId, long helperId, String result) {
        CheckCase c = helperCase(caseId, helperId);
        requireStage(c, CaseStage.HELPER_ARRIVED);
        Household h = households.get(c.getHouseholdId());
        switch (result) {
            case "OK" -> {
                add(h, c, helperActor(h), "확인 결과: 괜찮으세요");
                close(h, c, CaseResult.HELPER_OK);
                h.state = HouseholdState.NORMAL;
            }
            case "ABSENT" -> {
                add(h, c, helperActor(h), "확인 결과: 안 계세요");
                add(h, c, "규칙", "자녀에게 '집에 안 계세요' 알림");
                close(h, c, CaseResult.HELPER_ABSENT);
                h.state = HouseholdState.CONCERN;
            }
            case "NEED_HELP" -> {
                add(h, c, helperActor(h), "확인 결과: 도움 필요");
                emergency(h, c.getKind(), "당번 '도움 필요' → 119 요청");
            }
            default -> throw new CareException("result는 OK, ABSENT, NEED_HELP 중 하나");
        }
        return doneCase(h, c);
    }

    /** 음성 보고 (앱이 받아 적은 글) */
    public synchronized Views.CaseView helperReport(long caseId, long helperId, String text) {
        CheckCase c = c(caseId);
        Household h = households.get(c.getHouseholdId());
        if (h.getHelper().id() != helperId) throw new CareException("이 가구의 당번이 아님");
        if (isBlank(text)) throw new CareException("보고 내용이 비어 있음");
        c.helperReport = text.strip();
        add(h, c, helperActor(h), "음성 보고 · " + c.helperReport);
        add(h, c, "규칙", "가족에게 보고 전달");
        return doneCase(h, c);
    }

    // ---------- 날씨 (한파·폭염 특보) ----------

    public synchronized Weather weather() { return weather; }

    /** 오늘 집중 확인 대상인지 (특보 중 + 해당 날씨 취약). 전화 모듈이 대본·재전화를 고를 때 쓴다 */
    public synchronized boolean focus(long householdId) { return h(householdId).focus(weather); }

    /**
     * 분석 규칙: 특보가 새로 뜨거나 바뀌면 해당 날씨 취약 가구를 오늘 집중 확인 대상으로 올린다.
     * 같은 특보에서 기온만 바뀌면 기록은 남기지 않는다.
     */
    public synchronized void weatherChanged(Weather w) {
        Weather before = weather;
        weather = w;
        boolean changed = before.kind() != w.kind() || !Objects.equals(before.level(), w.level());
        if (!changed) {
            sse.broadcast("change", Map.of("weather", true));
            return;
        }
        for (Household h : households.values()) {
            boolean was = h.focus(before), now = h.focus(w);
            if (now) {
                add(h, null, "분석", w.title() + "(" + w.source() + ") · " + h.vulnerableLabel(w.kind())
                        + " → 오늘 집중 확인 · 안부전화에 " + (w.kind() == Weather.Kind.COLD ? "난방" : "더위 대비") + " 질문 추가, 안 받으면 다시 걸기");
            } else if (was) {
                add(h, null, "분석", before.title() + " 해제 → 집중 확인 끝");
            }
            h.updatedAt = LocalDateTime.now();
            judge(h);
        }
        sse.broadcast("change", Map.of("weather", true));
    }

    // ---------- 안부전화 시간 (자녀 앱 설정) ----------

    private static final java.util.regex.Pattern HHMM = java.util.regex.Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");

    public synchronized List<String> callTimes(long id) { return h(id).getCallTimes(); }

    /** 하루 최대 4번. 빈 목록이면 자동 안부전화를 끈다 */
    public synchronized List<String> setCallTimes(long id, List<String> times) {
        Household h = h(id);
        if (times == null) throw new CareException("times가 비어 있음");
        List<String> sorted = times.stream().map(String::strip).distinct().sorted().toList();
        if (sorted.size() > 4) throw new CareException("안부전화는 하루 4번까지");
        for (String t : sorted) {
            if (!HHMM.matcher(t).matches()) throw new CareException("시각은 HH:mm (예: 07:00): " + t);
        }
        h.setCallTimes(sorted);
        callTimesListener.accept(id, sorted);
        add(h, null, "자녀 앱", sorted.isEmpty() ? "자동 안부전화 끔" : "안부전화 시간 " + String.join(", ", sorted) + "로 정함");
        done(h);
        return sorted;
    }

    /** 전화 모듈 등이 남기는 기록 한 줄 (예: "10분 뒤 다시 걸기") */
    public synchronized void note(long householdId, String actor, String text) {
        Household h = h(householdId);
        add(h, openCase(householdId).orElse(null), actor, text);
        done(h);
    }

    // ---------- 관제 ----------

    public synchronized Views.CaseView opsClose(long caseId, String note) {
        CheckCase c = openOnly(caseId);
        Household h = households.get(c.getHouseholdId());
        add(h, c, "관제", "마감" + (isBlank(note) ? "" : " · " + note.strip()));
        close(h, c, CaseResult.OPS_CLOSED);
        h.state = HouseholdState.NORMAL;
        return doneCase(h, c);
    }

    /** 시연 처음 상태로 */
    public synchronized void reset() {
        load();
        sse.broadcast("change", Map.of("reset", true));
    }

    // ---------- 규칙 ----------

    private void openNoAnswer(Household h) {
        CheckCase c = newCase(h, CaseKind.NO_ANSWER, CaseStage.FAMILY);
        h.state = HouseholdState.NEED_CHECK;
        if (h.getGuardians().isEmpty()) {
            toHelper(h, c, "연결된 가족 없음");
            return;
        }
        h.getGuardians().forEach(g -> c.family.put(g.id(), FamilyAnswer.NOTIFIED));
        add(h, c, "규칙", "자녀 " + h.getGuardians().size() + "명에게 동시에 확인 요청 알림");
        // 0단계: 다른 생존 신호부터 본다. 있으면 심리고립 대응(연락 사다리)은 열지 않는다 (휴대폰만 안 받은 경우 과잉 대응 막기)
        var recent = signals == null ? List.<com.meonjeobom.incident.LifeSignals.Seen>of() : signals.recent(h.getId(), java.time.Duration.ofHours(signalHours));
        if (!recent.isEmpty()) {
            add(h, c, "예방 에이전트", "다른 생존 신호 있음 (" + com.meonjeobom.incident.LifeSignals.describe(recent) + ") → 심리고립 대응은 열지 않고 자녀 확인과 다음 안부전화로");
            return;
        }
        add(h, c, "예방 에이전트", "다른 생존 신호 " + signalHours + "시간 안에 없음 (부모님 앱·위치·봄이 대화)"
                + (h.getCrisis().isEmpty() ? "" : " + 위기정보 " + String.join("·", h.getCrisis())) + " → 심리고립 대응을 열어요");
        events.publishEvent(new NoAnswerEvent(h.getId()));
    }

    private void toHelper(Household h, CheckCase c, String why) {
        c.stage = CaseStage.HELPER_REQUESTED;
        if (!h.hasHelper()) {
            c.helperDeclined = true; // 대시보드에 '관제가 직접 연락 필요'로 뜬다
            add(h, c, "규칙", why + " → " + h.getDong() + " 당번이 아직 없음 → 관제가 직접 연락 필요");
            return;
        }
        Person p = h.getHelper();
        add(h, c, "규칙", why + " → 당번 " + p.name() + "(" + p.role() + ")에게 확인 요청 (주소와 요청만 공유)");
    }

    private void emergency(Household h, CaseKind kind, String why) {
        CheckCase c = openCase(h.getId()).orElseGet(() -> newCase(h, kind, CaseStage.EMERGENCY));
        c.stage = CaseStage.EMERGENCY;
        c.tryingGuardianId = null;
        h.state = HouseholdState.EMERGENCY;
        add(h, c, "규칙", why);
        add(h, c, "규칙", "자녀 전원과 당번 " + h.getHelper().name() + "에게 동시 알림");
    }

    /** 판단·대응 규칙: 점수가 '위험'으로 처음 올라가면 기록하고 확인 요청을 맨 위로 올린다 */
    private void judge(Household h) {
        RiskRule.Risk r = risk(h);
        if (r.danger() && !h.dangerNoticed) {
            h.dangerNoticed = true;
            Optional<CheckCase> c = openCase(h.getId());
            add(h, c.orElse(null), "판단", "위험 " + r.score() + "점 · " + String.join(", ", r.reasons()));
            add(h, c.orElse(null), "대응", "자녀 전원에게 '위험' 다시 알림 · 상황실 맨 위로 (확인 담당자는 정하는 중)");
        } else if (!r.danger()) {
            h.dangerNoticed = false;
        }
    }

    private RiskRule.Risk risk(Household h) { return RiskRule.of(h, weather, LocalDate.now()); }

    private Views.WeatherView weatherView() {
        int focus = (int) households.values().stream().filter(h -> h.focus(weather)).count();
        return new Views.WeatherView(weather.kind().name(), weather.kind().label, weather.level(), weather.title(),
                weather.active(), weather.tempC(), weather.source(), weather.at(), focus);
    }

    private CheckCase newCase(Household h, CaseKind kind, CaseStage stage) {
        CheckCase c = new CheckCase(caseSeq.incrementAndGet(), h.getId(), kind, stage);
        cases.put(c.getId(), c);
        add(h, c, "규칙", "확인 건 #" + c.getId() + " 열림 · " + kind.label);
        return c;
    }

    private void close(Household h, CheckCase c, CaseResult result) {
        c.stage = CaseStage.CLOSED;
        c.result = result;
        c.closedAt = LocalDateTime.now();
        c.tryingGuardianId = null;
        add(h, c, "규칙", "확인 건 #" + c.getId() + " 끝 · " + result.label);
    }

    // ---------- 도우미 ----------

    private Household h(long id) {
        Household h = households.get(id);
        if (h == null) throw new CareException("없는 가구: " + id);
        return h;
    }

    private CheckCase c(long id) {
        CheckCase c = cases.get(id);
        if (c == null) throw new CareException("없는 확인 건: " + id);
        return c;
    }

    private CheckCase openOnly(long id) {
        CheckCase c = c(id);
        if (!c.isOpen()) throw new CareException("이미 끝난 확인 건: " + id);
        return c;
    }

    private CheckCase helperCase(long caseId, long helperId) {
        CheckCase c = openOnly(caseId);
        if (households.get(c.getHouseholdId()).getHelper().id() != helperId) throw new CareException("이 가구의 당번이 아님");
        return c;
    }

    private static void requireStage(CheckCase c, CaseStage stage) {
        if (c.stage != stage) throw new CareException("지금 단계(" + c.stage.label + ")에서는 할 수 없음");
    }

    private Optional<CheckCase> openCase(long householdId) {
        return cases.values().stream().filter(c -> c.getHouseholdId() == householdId && c.isOpen()).findFirst();
    }

    private String helperActor(Household h) { return "당번 앱 · " + h.getHelper().name(); }

    private void add(Household h, CheckCase c, String actor, String text) {
        log.add(new TimelineEntry(LocalDateTime.now(), h.getId(), c == null ? null : c.getId(), actor, text));
        if (log.size() > 2000) log.subList(0, 500).clear();
    }

    private Views.HouseholdView done(Household h) {
        h.updatedAt = LocalDateTime.now();
        judge(h);
        sse.broadcast("change", Map.of("householdId", h.getId()));
        return view(h);
    }

    private Views.CaseView doneCase(Household h, CheckCase c) {
        done(h);
        return view(c);
    }

    private Views.Summary summary() {
        LocalDate today = LocalDate.now();
        Collection<Household> hs = households.values();
        int called = (int) hs.stream().filter(h -> h.lastCall != null && h.lastCall.at().toLocalDate().equals(today)).count();
        int helperOut = (int) cases.values().stream().filter(c -> c.isOpen() && HELPER_STAGES.contains(c.stage)).count();
        return new Views.Summary(hs.size(), called,
                count(HouseholdState.NORMAL), count(HouseholdState.CONCERN), count(HouseholdState.NEED_CHECK),
                helperOut, count(HouseholdState.EMERGENCY),
                (int) cases.values().stream().filter(CheckCase::isOpen).count(),
                (int) hs.stream().filter(h -> h.focus(weather)).count(),
                (int) hs.stream().filter(h -> risk(h).danger()).count());
    }

    private int count(HouseholdState s) {
        return (int) households.values().stream().filter(h -> h.state == s).count();
    }

    private Views.HouseholdView view(Household h) {
        List<String> vul = h.getVulnerable().entrySet().stream()
                .map(e -> e.getKey().label + (e.getValue() == null ? "" : "(" + e.getValue() + ")")).toList();
        return new Views.HouseholdView(h.getId(), h.getName(), h.getDong(), h.getAddress(), h.state.name(), h.state.label,
                h.getCallTime(), h.lastCall, h.getGuardians(), h.getHelper(),
                openCase(h.getId()).map(CheckCase::getId).orElse(null), h.updatedAt,
                vul, h.focus(weather), risk(h), h.missedCalls, h.lastActivity, h.getLat(), h.getLng(), h.getCrisis());
    }

    private Views.CaseView view(CheckCase c) {
        Household h = households.get(c.getHouseholdId());
        List<Views.FamilyView> fam = c.family.entrySet().stream().map(e -> {
            Person g = h.guardian(e.getKey());
            return new Views.FamilyView(g.id(), g.name(), g.role(), e.getValue().name(), e.getValue().label);
        }).toList();
        String trying = c.tryingGuardianId == null ? null : h.guardian(c.tryingGuardianId).name();
        List<TimelineEntry> tl = log.stream().filter(e -> Objects.equals(e.caseId(), c.getId())).toList();
        return new Views.CaseView(c.getId(), h.getId(), h.getName(), h.getDong(), h.getAddress(),
                c.getKind().name(), c.getKind().label, c.stage.name(), c.stage.label,
                c.result == null ? null : c.result.name(), c.result == null ? null : c.result.label,
                c.getOpenedAt(), c.closedAt, fam, trying, h.getHelper(), c.helperReport, c.helperDeclined, tl,
                risk(h), h.focus(weather), h.getLat(), h.getLng());
    }

    private void load() {
        households.clear();
        cases.clear();
        log.clear();
        caseSeq.set(0);
        DemoSeed.households().forEach(h -> households.put(h.getId(), h));
        registeredSource.get().forEach(h -> households.put(h.getId(), h));
    }

    // ---------- 가입한 가구 (account 패키지가 DB에서 읽어 넣음) ----------

    /** 가입 가구를 주는 곳. 시연 초기화(reset) 때도 다시 읽어 시연 가구 뒤에 붙인다 */
    private java.util.function.Supplier<List<Household>> registeredSource = List::of;
    /** 안부전화 시간이 바뀌면 DB에 저장하게 알려 준다 */
    private java.util.function.BiConsumer<Long, List<String>> callTimesListener = (id, t) -> {};

    public synchronized void useRegistered(java.util.function.Supplier<List<Household>> source,
                                           java.util.function.BiConsumer<Long, List<String>> onCallTimes) {
        this.registeredSource = source;
        this.callTimesListener = onCallTimes;
        source.get().forEach(h -> households.put(h.getId(), h));
        sse.broadcast("change", Map.of("registered", true));
    }

    /** 새로 가입한 가구를 관제에 올린다 */
    public synchronized Views.HouseholdView register(long id, String name, String dong, String address, String phone,
                                                     List<Person> guardians, Person helper, List<String> callTimes,
                                                     Double lat, Double lng) {
        if (households.containsKey(id)) throw new CareException("이미 있는 가구: " + id);
        Household h = new Household(id, name, dong, address, guardians, helper, String.join(",", callTimes)).withPhone(phone).at(lat, lng);
        households.put(id, h);
        add(h, null, "가입", "자녀 앱에서 부모님 등록 · 당번 " + (h.hasHelper() ? h.getHelper().name() : "미배정"));
        return done(h);
    }

    /** 부모님 등록 해제: 관제에서 가구와 그 기록을 지운다 */
    public synchronized void unregister(long householdId) {
        households.remove(householdId);
        cases.values().removeIf(c -> c.getHouseholdId() == householdId);
        log.removeIf(e -> e.householdId() == householdId);
        sse.broadcast("change", Map.of("householdId", householdId));
    }

    /** 형제 한 명이 탈퇴 */
    public synchronized void removeGuardian(long householdId, long guardianId) {
        Household h = households.get(householdId);
        if (h == null) return;
        h.removeGuardian(guardianId);
        done(h);
    }

    /** 형제가 초대 번호로 들어옴 */
    public synchronized void addGuardian(long householdId, Person guardian) {
        Household h = h(householdId);
        h.addGuardian(guardian);
        add(h, null, "가입", guardian.name() + "(" + guardian.role() + ") 가족으로 참여");
        done(h);
    }

    /** 부모님 앱이 연결 번호로 연결됨 */
    public synchronized void parentLinked(long householdId) {
        Household h = h(householdId);
        add(h, null, "가입", "부모님 앱 연결 완료");
        done(h);
    }

    /** 당번이 가입하면 그 동에서 당번이 없는 가구를 맡는다. 맡은 가구 수를 돌려준다 */
    public synchronized int assignHelper(String dong, Person helper) {
        int n = 0;
        for (Household h : households.values()) {
            if (!h.getDong().equals(dong) || h.hasHelper()) continue;
            h.setHelper(helper);
            add(h, null, "가입", "당번 " + helper.name() + "(" + helper.role() + ") 배정");
            done(h);
            n++;
        }
        return n;
    }

    public synchronized List<Long> householdIds() { return List.copyOf(households.keySet()); }

    /** 안부전화 받을 번호. 시연 가구는 비어 있음 (전화 모듈이 시연 번호를 씀) */
    public synchronized Optional<String> phoneOf(long id) { return Optional.ofNullable(h(id).getPhone()); }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }

    private static String nz(String s) { return s == null ? "" : s; }
}
