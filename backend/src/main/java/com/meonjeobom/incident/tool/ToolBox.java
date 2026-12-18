package com.meonjeobom.incident.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.meonjeobom.external.MapLive;
import com.meonjeobom.incident.Incident;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.calc.*;
import com.meonjeobom.incident.data.GeoData;
import com.meonjeobom.incident.data.GeoData.Place;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.incident.engine.Tool;
import com.meonjeobom.incident.engine.Tool.Result;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static com.meonjeobom.incident.calc.CostCalculator.man;
import static com.meonjeobom.incident.calc.CostCalculator.won;

/**
 * 에이전트가 쓰는 도구 모음 (플레이북 tools 에 적는 이름 → 도구).
 * 데이터 조회와 계산은 전부 여기서 코드로 한다. 결과마다 출처(Source)를 단다.
 * DEMO_MODE=true 면 외부 실시간 API 대신 시연 대본 값을 쓴다 (시연이 외부 상태에 흔들리지 않게).
 */
@Component
public class ToolBox {
    private final GeoData geo;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.MoodCheck moodCheck;
    private final MapLive live;
    private final Profiles profiles;
    private final boolean demoMode;
    @org.springframework.beans.factory.annotation.Autowired private com.meonjeobom.medication.Medications medications;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.data.Welfare welfare;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.MissingKit missingKit;
    @org.springframework.beans.factory.annotation.Autowired(required = false) @org.springframework.context.annotation.Lazy private com.meonjeobom.incident.MissingSearch missingSearch;
    private final Map<String, Tool> tools = new LinkedHashMap<>();

    public ToolBox(GeoData geo, MapLive live, Profiles profiles, @Value("${demo.mode:false}") boolean demoMode) {
        this.geo = geo;
        this.live = live;
        this.profiles = profiles;
        this.demoMode = demoMode;
        tools.put("detectSignal", this::detectSignal);
        tools.put("nearestEr", this::nearestEr);
        tools.put("erMedNote", this::erMedNote);
        tools.put("cognitiveNow", this::cognitiveNow);
        tools.put("caregiverPlan", this::caregiverPlan);
        tools.put("painRecheck", this::painRecheck);
        tools.put("lastLocation", this::lastLocation);
        tools.put("searchSummary", inc -> missingSearch == null ? Result.none() : missingSearch.summary(inc.id)); // 찾은 뒤 중재: 수색 현황 브리핑 요약
        tools.put("missingSheet", inc -> missingKit == null ? Result.none() : missingKit.sheetTool(inc)); // 실종 신고 정보 한 장 (MissingKit)
        tools.put("dementiaCost", this::dementiaCost);
        tools.put("brainPlan", this::brainPlan);
        tools.put("voucherGuide", this::voucherGuide);
        tools.put("socialPrograms", this::socialPrograms);
        tools.put("afterFoundCare", this::afterFoundCare);
        tools.put("shareGuide", this::shareGuide);
        tools.put("hyodoPlan", this::hyodoPlan);
        tools.put("followUpRole", this::followUpRole);
        tools.put("nearestPolice", this::nearestPolice);
        tools.put("safe182Count", this::safe182Count);
        tools.put("dementiaCenter", this::dementiaCenter);
        tools.put("contactLadder", this::contactLadder);
        tools.put("matchCoverages", this::matchCoverages);
        tools.put("estimateCost", this::estimateCost);
        tools.put("supportPrograms", this::supportPrograms);
        tools.put("ltcGrade", this::ltcGrade);
        tools.put("compareHospitals", this::compareHospitals);
        tools.put("durElderly", this::durElderly);
        tools.put("homecareCenters", this::homecareCenters);
        tools.put("rehabPlan", this::rehabPlan);
        tools.put("detectConflicts", this::detectConflicts);
        tools.put("makeRoles", this::makeRoles);
        tools.put("makeDecisions", this::makeDecisions);
        tools.put("makeDeadlines", this::makeDeadlines);
        tools.put("briefFamily", this::briefFamily);
        tools.put("homeHazards", this::homeHazards);
        tools.put("accidentSpots", this::accidentSpots);
        tools.put("nextEntrance", this::nextEntrance);
        tools.put("missingPrevent", this::missingPrevent);
        tools.put("wanderCost", this::wanderCost);
        tools.put("cctvCenter", this::cctvCenter);
        tools.put("nearestFire", this::nearestFire);
        tools.put("coldShelter", this::coldShelter);
        tools.put("recoveryWatch", this::recoveryWatch);
        tools.put("draftForms", this::draftForms);
        tools.put("customCare", inc -> customCare == null ? Result.none() : customCare.prepare(inc));
        tools.put("isolationWatch", inc -> isolationWatch == null ? Result.none() : isolationWatch.plan(inc));
        tools.put("cognitiveTrend", inc -> cognitiveTrend == null ? Result.none() : cognitiveTrend.plan(inc)); // 대화 패턴 (계획서 표 8 ① 예방)
        tools.put("precursorTrend", inc -> precursorTrend == null ? Result.none() : precursorTrend.plan(inc)); // 통증 전조 추적 (계획서 표 8 ② 예방)
        tools.put("socialMatch", inc -> socialMatch == null ? Result.none() : socialMatch.prepare(inc));
    }

    public Map<String, Tool> all() { return Collections.unmodifiableMap(tools); }

    // =====================================================================
    // 첫 칸
    // =====================================================================

    /**
     * 예방 에이전트의 감지 보고: 어디서(안부전화·말벗·SOS·무응답·가족 메모) 무엇을 감지했고 어떤 판정으로 이 사고를 열었는지.
     * 증상 낱말은 여기 쓰지 않는다 (관제에도 가는 줄). 근거 구절은 가족 화면 경고 카드에만 있다.
     */
    Result detectSignal(Incident inc) {
        Object w0 = inc.memo("warning");
        String next = switch (inc.type()) {
            case ISOLATION -> "중재 에이전트가 연락 사다리를 시작해요";
            case MISSING -> "행정 에이전트가 112·지구대를 찾고 신고 정보를 모아요";
            case COGNITIVE -> "치료·회복 에이전트가 지금 할 일을 정리해요";
            default -> "치료·회복 에이전트가 응급실을 찾아요";
        };
        String trigger = String.valueOf(Objects.requireNonNullElse(inc.memo(com.meonjeobom.incident.Orchestrator.TRIGGER), ""));
        List<Finding> f = new ArrayList<>();
        String head;
        if (w0 instanceof Warning w) {
            String via = w.via() == null ? "AI 안부전화" : w.via();
            boolean emergency = "EMERGENCY".equals(w.level());
            int ai = w.aiSigns() == null ? 0 : w.aiSigns().size();
            head = via + "에서 " + (emergency ? "응급 " : "") + "위험 신호 " + w.signs().size() + "개를 감지 → " + inc.type().label + " 대응을 열었어요 · " + next;
            f.add(new Finding("감지 경로 · " + via + " (부모님 말을 Gemini가 읽고 단서와 근거 구절만 뽑음" + (ai > 0 ? ", " + ai + "개 보탬" : "") + ")",
                    Source.now(via + " 통화 기록")));
            f.add(new Finding("판정 · 코드 규칙(RedFlagRules)이 " + (emergency ? "응급" : "진료 권함") + "으로 판정 · AI가 판정하지 않음",
                    Source.of("함께이음 위험 신호 규칙표 (코드)")));
        } else if (inc.memo("wander") instanceof String wd) {
            String[] p = wd.split("\\|", 2);
            head = "위치 공유에서 평소 범위를 벗어난 것을 감지 → " + inc.type().label + " 대응을 열었어요 · " + next;
            f.add(new Finding("감지 경로 · 위치 공유 · " + p[0], Source.now("위치 공유 (가족만)")));
            f.add(new Finding("판정 · 규칙: 평소 범위는 지난 기록으로 계산 (" + (p.length > 1 ? p[1] : "") + ") · 예측 AI가 아님", Source.of("함께이음 이탈 감지 규칙 (코드)")));
        } else if (trigger.contains("도와주세요")) {
            head = "부모님이 '도와주세요'를 누르셨어요 → " + inc.type().label + " 대응을 열었어요 · " + next;
            f.add(new Finding("감지 경로 · 부모님 앱 '도와주세요' 버튼", Source.now("부모님 앱")));
        } else if (trigger.contains("무응답")) {
            head = trigger + " · " + next;
            f.add(new Finding("감지 경로 · AI 안부전화를 받지 않으심", Source.now("AI 안부전화 기록")));
        } else {
            head = (trigger.isBlank() ? "가족이 알린 상황" : trigger) + " → " + next;
            f.add(new Finding("감지 경로 · 가족이 알림 (앱에서 입구 선택 또는 메모)", Source.now("가족 앱")));
        }
        // 위기가구 정보 (한국사회보장정보원 위기정보와 같은 종류. 지금은 시연용 모의 값만)
        List<String> crisis = signals == null ? List.of() : signals.crisis(inc.senior.id());
        if (!crisis.isEmpty())
            f.add(new Finding("위기정보 " + crisis.size() + "종 · " + String.join(", ", crisis) + " · 실제 연계는 지자체 권한 (사회보장정보원 위기가구 발굴 정보)",
                    Source.of("시연용 모의 위기정보 (실제 데이터 아님)")));
        return new Result(head, f);
    }

    /** 가까운 응급실 3곳 + 실시간 병상 */
    Result nearestEr(Incident inc) {
        // 외상골절은 수술이 관건 (계획서 사례 ③ "수술 가능한 곳을 찾는 것도 일"): 가까운 5곳을 보고 실시간 수술실이 빈 곳을 먼저
        boolean surgeryFirst = inc.type() == IncidentType.FRACTURE || inc.type() == IncidentType.MISSING && inc.admitted();
        // 치과병원 응급실은 골절·급성 통증을 받지 않으므로 후보에서 뺀다
        List<Place> near = geo.nearest("er", inc.senior.lat(), inc.senior.lng(), (surgeryFirst ? 5 : 3) + 2).stream()
                .filter(p -> p.name() == null || !p.name().contains("치과")).limit(surgeryFirst ? 5 : 3).toList();
        Map<String, MapLive.Beds> beds = Map.of();
        boolean liveOk = false;
        if (!demoMode) {
            try { beds = live.now().er(); liveOk = !beds.isEmpty(); } catch (RuntimeException e) { /* 병상 없이 거리만 */ }
        }
        JsonNode demoEr = profiles.demo().path("er");
        record Row(FirstItem item, Integer surgery, double km) {}
        List<Row> rows = new ArrayList<>();
        int i = 0;
        for (Place p : near) {
            MapLive.Beds b = liveOk && p.id() != null ? beds.get(p.id()) : null;
            Integer bed = b == null ? null : b.er(), surgery = b == null ? null : b.surgery(), ward = b == null ? null : b.ward();
            if (!liveOk && demoMode && i < demoEr.size()) {
                bed = demoEr.get(i).path("beds").asInt();
                if (demoEr.get(i).has("ortho")) surgery = demoEr.get(i).path("ortho").asBoolean() ? 1 : 0;
            }
            long minutes = Math.max(3, Math.round(p.km() * 4 + 1));
            String detail = (bed == null ? "병상 확인 필요" : "응급실 병상 " + Math.max(bed, 0))
                    + (surgeryFirst && surgery != null ? " · 수술실 " + (surgery > 0 ? "빈 곳 있음" : "지금 없음") : "")
                    + (surgeryFirst && ward != null ? " · 입원실 " + Math.max(ward, 0) : "")
                    + " · " + p.km() + "km · 차로 " + minutes + "분"
                    + (inc.type().admitted && nursingOf(p.name()).isPresent() ? " · 간호·간병통합 병동 있음" : "");
            Source src = liveOk ? Source.now("응급의료포털 실시간 병상" + (surgeryFirst ? "·수술실" : ""))
                    : demoMode ? Source.now("응급의료포털 실시간 병상 (시연 값)") : Source.of(geo.sourceOf("er"));
            rows.add(new Row(new FirstItem(com.meonjeobom.incident.Ko.shortName(p.name()), detail, p.lat(), p.lng(), p.tel(), src), surgery, p.km()));
            i++;
        }
        if (surgeryFirst) rows.sort(Comparator.comparingInt((Row r) -> r.surgery() == null ? 1 : r.surgery() > 0 ? 0 : 2).thenComparingDouble(Row::km));
        List<FirstItem> items = rows.stream().limit(3).map(Row::item).toList();
        String chosen = inc.hospital();
        inc.first(new First(firstTitle(inc, "가까운 응급실"), List.copyOf(items), chosen));
        if (items.isEmpty()) return Result.of("가까운 응급실을 찾지 못했어요 · 119에 물어봐 주세요");
        FirstItem top = items.get(0);
        List<Finding> f = new ArrayList<>(List.of(new Finding(top.name() + " · " + top.detail(), top.source())));
        if (surgeryFirst)
            f.add(new Finding("수술실이 지금 빈 곳을 먼저 놓았어요 · 정형외과 수술이 되는지는 구급대·병원에 꼭 확인 (실시간 값은 수술 가능을 보장하지 않아요)",
                    Source.of("치료·회복 규칙 (외상은 수술실 가용 우선)")));
        return new Result((surgeryFirst ? "수술실이 빈 응급실 먼저 " : "가까운 응급실 ") + items.size() + "곳을 찾았어요 · 첫째 " + top.name(), f);
    }

    private static final String[] BLOOD_THINNERS = {"아스피린", "와파린", "클로피도그렐", "플라빅스", "리바록사반", "자렐토", "아픽사반", "엘리퀴스", "에독사반", "릭시아나", "다비가트란", "프라닥사"};

    /**
     * 첫 칸에서 바로 (계획서 사례 ② "혈압약과 충돌하지 않는 응급 처치"): 응급실·구급대원에게 알릴 복용약.
     * 무엇을 처치할지는 의료진 몫이라 말하지 않고, 알려야 할 사실(약 목록·피를 묽게 하는 약·DUR 병용금기·알레르기)만 정리한다.
     */
    Result erMedNote(Incident inc) {
        if (!inc.consent.health() || inc.health.medicines().isEmpty()) return Result.none();
        List<String> names = inc.health.medicines().stream().map(m -> m.split(" ")[0]).distinct().toList();
        List<String> blood = names.stream().filter(n -> containsAny(n, BLOOD_THINNERS)).toList();
        Source mine = Source.of("가족이 등록한 건강 정보");
        List<Finding> f = new ArrayList<>();
        f.add(new Finding("드시는 약 " + names.size() + "가지 · " + String.join(", ", names) + " · 구급대원·응급실에 이 목록을 그대로 보여 주기", mine));
        if (!blood.isEmpty())
            f.add(new Finding(String.join(", ", blood) + " · 피를 잘 멎지 않게 하는 약 · 출혈·수술 판단에 중요해서 가장 먼저 말하기",
                    Source.of("가족이 등록한 건강 정보 · 항혈전제 분류")));
        var check = medications.check(inc.health.medicines());
        Source dur = Source.of("DUR · " + check.source());
        for (var c : check.pairs()) f.add(new Finding(c.a() + " + " + c.b() + " · 함께 쓰면 안 되는 조합 · 의료진에게 알리기", dur));
        for (String a : inc.health.allergies()) f.add(new Finding(a + " 알레르기 · 병원에 전하기", mine));
        inc.memo("medCard", "드시는 약: " + String.join(", ", names) + "."
                + (blood.isEmpty() ? "" : " " + String.join(", ", blood) + "은 피를 잘 멎지 않게 하는 약이라 가장 먼저 말해 주세요.")
                + (inc.health.allergies().isEmpty() ? "" : " 알레르기: " + String.join(", ", inc.health.allergies()) + "."));
        return new Result("응급실에 알릴 약 " + names.size() + "가지를 약 카드로 정리했어요" + (blood.isEmpty() ? "" : " · " + blood.get(0) + " 복용 중"), f);
    }

    /**
     * 인지장애 첫 칸 '지금 판단' (계획서 사례 ① "섬망인지 치매인지, 응급실을 가야 하는지"):
     * 갑자기 생겼으면 섬망부터(응급) · 서서히면 검진 · 지금 대하는 법 · 가족 마음 상담. 판단 기준은 시간(갑자기/서서히) 하나라 코드 문장으로 둔다.
     */
    Result cognitiveNow(Incident inc) {
        Source rule = Source.of("응급 안내 규칙 (갑작스러운 변화·발열은 섬망 의심)");
        Source call = Source.of("중앙치매센터 치매상담콜센터");
        List<FirstItem> items = new ArrayList<>();
        items.add(new FirstItem("119", "몇 시간~며칠 사이 갑자기 생겼거나 열·처짐이 있으면 섬망일 수 있어요 · 응급", null, null, "119", rule));
        items.add(new FirstItem("치매상담콜센터", "지금 어떻게 대할지 · 가족 마음 상담 · 24시간", null, null, "1899-9988", call));
        List<Place> near = geo.nearest("dementia", inc.senior.lat(), inc.senior.lng(), 1);
        Source center = Source.of("중앙치매센터 치매안심센터 현황");
        for (Place p : near) items.add(new FirstItem(p.name(), "몇 달에 걸쳐 서서히 나빠졌으면 무료 검진 예약 · " + p.km() + "km", p.lat(), p.lng(), p.tel(), center));
        inc.first(new First(firstTitle(inc, "지금 판단 · 갑자기 생겼으면 섬망부터"), List.copyOf(items), null));
        List<Finding> f = new ArrayList<>();
        f.add(new Finding("갑자기 생긴 혼란·환각·공격적인 말과 행동은 섬망일 수 있어요 · 열, 소변 문제, 새로 드신 약, 물을 못 드심이 흔한 원인 → 검진을 기다리지 말고 오늘 진료나 119", rule));
        f.add(new Finding("지금은 말로 맞서거나 바로잡지 않기 · 위험한 물건 치우기 · 한 걸음 물러나 서로 안전 먼저", call));
        f.add(new Finding("나를 몰라보셔도 병 때문이에요 · 혼자 감당하지 말고 1899-9988에서 가족 상담도 받을 수 있어요", call));
        return new Result("지금 판단: 갑자기 생겼으면 섬망부터(119·오늘 진료), 서서히면 치매안심센터 검진", f);
    }

    /** 가까운 지구대·파출소 */
    Result nearestPolice(Incident inc) {
        List<Place> near = geo.nearest("police", inc.senior.lat(), inc.senior.lng(), 3);
        Source src = Source.of("경찰청 지구대·파출소 현황");
        List<FirstItem> items = near.stream().map(p -> new FirstItem(p.name(), p.km() + "km · " + (p.addr() == null ? "" : p.addr()),
                p.lat(), p.lng(), "112", src)).toList();
        inc.first(new First(firstTitle(inc, "112 신고 · 가까운 지구대"), items, null));
        if (items.isEmpty()) return Result.of("112에 바로 신고해 주세요");
        return Result.of("112 신고 · 가까운 곳은 " + items.get(0).name() + " (" + near.get(0).km() + "km)",
                new Finding("가까운 지구대 · " + items.get(0).name() + " " + near.get(0).km() + "km", src));
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.location.LocationService location;

    /**
     * 실종 첫 칸에 마지막 위치 (계획서 사례 ④ "어디에 있든 어머니의 위치를 실시간으로"). 어머님이 위치 공유에 동의하셨을 때만, 가족만 본다.
     * 첫 칸에 지도 점으로 붙이고(관제에는 빼고 보낸다), 오늘 지나신 곳 수와 마지막 시각만 적는다
     */
    Result lastLocation(Incident inc) {
        if (location == null) return Result.none();
        var trail = location.trailIfShared(inc.senior.id());
        if (trail.isEmpty()) return Result.of("위치 공유가 꺼져 있어 마지막 위치는 없어요 · 다음엔 부모님 앱에서 켜 두세요");
        var last = trail.get(trail.size() - 1);
        boolean example = "예시".equals(last.source());
        long min = Math.max(0, java.time.Duration.between(last.at(), LocalDateTime.now()).toMinutes());
        String ago = min < 1 ? "방금" : min < 60 ? min + "분 전" : (min / 60) + "시간 전";
        Source src = Source.now("위치 공유 (가족만)" + (example ? " · 시연 예시 동선" : ""));
        First f = inc.first();
        if (f != null) {
            List<FirstItem> items = new ArrayList<>(f.items());
            items.add(0, new FirstItem("마지막 위치 · " + ago, "오늘 " + trail.size() + "곳을 지나셨어요 · 여기부터 찾아보세요", last.lat(), last.lng(), null, src));
            inc.first(new First(f.title(), List.copyOf(items), f.chosen()));
        }
        return Result.of("마지막 위치 " + ago + " · 오늘 동선 " + trail.size() + "곳 · 가족 모두 같은 지도를 봐요",
                new Finding("마지막 위치 " + ago + " · 동선 " + trail.size() + "곳 (지도에 표시)", src));
    }

    /** 실종경보 건수만. 이름·사진·주소는 쓰지 않는다 */
    Result safe182Count(Incident inc) {
        if (demoMode) return Result.none();
        try {
            MapLive.Missing m = live.now().missing();
            if (m == null) return Result.none();
            return new Result(null, List.of(new Finding("지금 전국 실종경보 " + m.total() + "건 (치매 어르신 " + m.dementia() + "건) · 신고가 빠를수록 빨리 찾아요",
                    Source.now("경찰청 안전Dream 실종경보 (건수만)"))));
        } catch (RuntimeException e) { return Result.none(); }
    }

    /** 치매안심센터 + 구별 치매 현황 */
    Result dementiaCenter(Incident inc) {
        List<Place> near = geo.nearest("dementia", inc.senior.lat(), inc.senior.lng(), 2);
        Source src = Source.of("중앙치매센터 치매안심센터 현황");
        List<FirstItem> items = near.stream().map(p -> new FirstItem(p.name(), p.km() + "km · " + nullToEmpty(p.tel()), p.lat(), p.lng(), p.tel(), src)).toList();
        if (inc.first() == null) inc.first(new First(firstTitle(inc, "치매안심센터 검진 예약"), items, null)); // '지금 판단' 첫 칸은 덮지 않는다
        List<Finding> f = new ArrayList<>();
        if (!items.isEmpty()) f.add(new Finding("만 60세 이상 선별검사 무료 (15~20분) · " + items.get(0).name() + " " + nullToEmpty(near.get(0).tel()), src));
        f.add(new Finding("검진 날 챙길 것: 신분증, 드시는 약(약 봉투), 평소와 달라진 점 메모, 보호자 동행", src));
        // 계획서 인지장애 대처: 상담 연결 + 갑작스러운 변화는 응급
        f.add(new Finding("어떻게 대해야 할지 막막하면 치매상담콜센터 1899-9988 (24시간)", Source.of("중앙치매센터 치매상담콜센터")));
        f.add(new Finding("며칠 사이 갑자기 혼란이 심해지거나 열이 나면 섬망일 수 있어요 · 검진을 기다리지 말고 응급실이나 119", Source.of("응급 안내 규칙 (갑작스러운 변화·발열)")));
        for (JsonNode s : geo.file("dementia_stats").path("items"))
            if (s.path("gu").asText().equals(inc.senior.gu()))
                f.add(new Finding(inc.senior.gu() + " 65세 이상 치매 추정 " + s.path("rate").asDouble() + "% · 경도인지장애 " + s.path("mciRate").asDouble() + "%",
                        Source.of(geo.sourceOf("dementia_stats"))));
        return new Result(items.isEmpty() ? "치매안심센터에 검진을 예약해 주세요" : items.get(0).name() + "에서 무료 검진을 받을 수 있어요", f);
    }

    /** 연락 사다리: 자녀 → 주민센터 → 119 */
    Result contactLadder(Incident inc) {
        inc.memo("ladderStep", 1);
        inc.memo("ladderAt", java.time.Instant.now());
        inc.first(new First(firstTitle(inc, "연락 사다리"), ladder(inc, 1, null), null));
        return Result.of("자녀 " + inc.family.size() + "명에게 먼저 알렸어요 · " + ladderMinutes + "분 안에 연락이 안 되면 주민센터, 그다음 119");
    }

    /** 단계 사이 기다리는 시간 (분). 시연에서는 관제의 '다음 단계로' 버튼으로 넘긴다 */
    @Value("${incident.ladder-minutes:10}") int ladderMinutes = 10;

    public int ladderMinutes() { return ladderMinutes; }

    /**
     * 연락 사다리 칸: step 은 지금 단계(1~3), resolvedBy 는 연락이 닿았을 때 누가 확인했는지 (그 뒤 단계는 필요 없음).
     * 2단계 주민센터는 어머님 집에서 가장 가까운 주민센터·행정복지센터 (한파쉼터 목록에서 찾음).
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.LifeSignals signals;
    @Value("${incident.signal-hours:3}") int signalHours = 3;

    /** 0단계: 다른 생존 신호 (부모님 앱·위치·봄이 대화·받은 안부전화). 무엇이 언제 왔는지만 */
    FirstItem signalCheck(Incident inc) {
        var recent = signals == null ? List.<com.meonjeobom.incident.LifeSignals.Seen>of() : signals.recent(inc.senior.id(), java.time.Duration.ofHours(signalHours));
        String detail = recent.isEmpty()
                ? "부모님 앱·위치 공유·봄이 대화 모두 " + signalHours + "시간 안에 신호 없음 → 사다리 시작"
                : com.meonjeobom.incident.LifeSignals.describe(recent) + " · 휴대폰만 안 받으셨을 수 있어요";
        return new FirstItem("0단계 · 다른 생존 신호 확인 (예방 에이전트)", detail, null, null, null, Source.now("함께이음 기록 (부모님 앱·위치·봄이)"), "DONE");
    }

    public List<FirstItem> ladder(Incident inc, int step, String resolvedBy) {
        Source src = Source.of("연락 사다리 규칙");
        Place office = geo.nearestOffice(inc.senior.lat(), inc.senior.lng());
        String[] state = new String[3];
        for (int i = 0; i < 3; i++) {
            int s = i + 1;
            state[i] = resolvedBy != null ? (s < step ? "DONE" : s == step ? "DONE" : "SKIPPED") : s < step ? "DONE" : s == step ? "NOW" : "NEXT";
        }
        String done = resolvedBy == null ? null : resolvedBy + " 연락이 닿았어요";
        Place fire = geo.nearest("fire119", inc.senior.lat(), inc.senior.lng(), 1).stream().findFirst().orElse(null);
        return List.of(signalCheck(inc),
                new FirstItem("1단계 · 자녀 " + inc.family.size() + "명에게 동시에 알림",
                        step == 1 && done != null ? done : "먼저 연락해 본 사람이 '연락됐어요'를 눌러요", null, null, null, src, state[0]),
                new FirstItem("2단계 · 주민센터 확인 요청" + (office == null ? "" : " · " + office.name()),
                        step == 2 && done != null ? done : (office == null ? "" : office.km() + "km · ") + "자녀가 모두 연락이 안 되면 (시연: 실제 요청은 안 나가요)",
                        office == null ? null : office.lat(), office == null ? null : office.lng(), null,
                        office == null ? src : Source.of(geo.sourceOf("shelter")), state[1]),
                new FirstItem("3단계 · 119 신고", step == 3 && done != null ? done
                        : "주민센터도 확인이 안 되면 바로 신고해요" + (fire == null ? "" : " · 가까운 " + fire.name() + " " + fire.km() + "km"),
                        null, null, "119", src, state[2]));
    }

    // =====================================================================
    // 비용
    // =====================================================================

    /** 담보 중 이번 사고에 걸리는 것만 고른다 */
    Result matchCoverages(Incident inc) {
        if (!inc.consent.insurance()) return Result.of("보험 공유에 동의하지 않으셔서 보험 없이 계산해요");
        if (inc.policies.isEmpty()) return Result.of("등록된 보험이 없어요 · 보험 캡처를 올리면 다시 계산해요");
        Set<String> wanted = switch (inc.type()) {
            case FRACTURE -> Set.of(CoverageTagger.CARE_DAY, CoverageTagger.INTEGRATED_WARD, CoverageTagger.DISEASE_SURGERY, CoverageTagger.INJURY_SURGERY,
                    CoverageTagger.INJURY_DISABILITY, CoverageTagger.FRACTURE_DX, CoverageTagger.HOSPITAL_DAY);
            default -> Set.of(CoverageTagger.CARE_DAY, CoverageTagger.INTEGRATED_WARD, CoverageTagger.DISEASE_SURGERY, CoverageTagger.HOSPITAL_DAY);
        };
        int total = 0;
        List<Finding> f = new ArrayList<>();
        for (Policy p : inc.policies) {
            total += Math.max(p.coverageCount(), p.coverages().size());
            Source src = Source.of("가족이 올린 보험 캡처 · " + p.insurer() + " (약관 원문이 아니라 캡처에 보인 담보 기준)");
            if ("SILSON".equals(p.kind()))
                f.add(new Finding("실손의료비 " + (p.silsonGeneration() == null ? "" : p.silsonGeneration() + "세대") + " · 입원 진료비 "
                        + Math.round(CostCalculator.facts(List.of(new Rules.CostLine("x", 100, "SILSON_COVERED", 0, null)), List.of(p), null).insuranceTotal()) + "%", src));
            for (Coverage c : p.coverages()) {
                if (Collections.disjoint(c.tags(), wanted)) continue;
                String amount = switch (c.unit()) { case "DAY" -> "1일 " + won(c.amount()); case "ONCE" -> won(c.amount()); default -> "해당 시"; };
                f.add(new Finding(c.name() + " · " + amount, src));
            }
        }
        inc.memo("coverageCount", f.size());
        return new Result("담보 " + total + "개 중 " + f.size() + "개 해당", f);
    }

    /** 예상 비용. 퇴원 통보 뒤에는 선택지별 비용도 계산해 둔다 */
    Result estimateCost(Incident inc) {
        var plan = Rules.get().cost(inc.type()).orElse(null);
        // 실종 뒤 다쳐서 입원하면 외상(골절) 비용 규칙으로 계산한다
        if (plan == null && inc.type() == IncidentType.MISSING && inc.admitted()) plan = Rules.get().cost(IncidentType.FRACTURE).orElse(null);
        if (plan == null) return Result.of("이번 사고는 병원비 계산 대상이 아니에요");
        // 행정 에이전트가 산정특례를 찾았으면 급여 본인부담을 5%로 계산한다 (그래서 급성통증은 행정이 비용보다 먼저 돈다)
        boolean severe = Boolean.TRUE.equals(inc.memo("severeSpecial"));
        Facts base = CostCalculator.facts(plan.base(), inc.policies, null, severe);
        inc.facts(base);
        Source src = Source.of("비용 규칙표 (평균 예상값) · 영수증이 오면 다시 계산");
        Finding severeNote = null;
        if (severe) {
            long without = CostCalculator.facts(plan.base(), inc.policies, null, false).net();
            if (without > base.net())
                severeNote = new Finding("산정특례가 적용되면 급여 본인부담이 20%에서 5%로 줄어 실부담이 약 " + man(without - base.net())
                        + " 줄어요 · 적용 여부는 의료진이 정해요", Source.of("국민건강보험공단 산정특례"));
        }
        if (inc.dischargeDate() != null && !plan.options().isEmpty()) {
            Map<String, Facts> options = new LinkedHashMap<>();
            for (Rules.CostOption o : plan.options()) options.put(o.key(), CostCalculator.option(o, inc.policies));
            inc.memo("optionFacts", options);
            StringBuilder sb = new StringBuilder();
            for (Rules.CostOption o : plan.options()) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(o.title()).append(" 실부담 약 ").append(man(options.get(o.key()).net()));
            }
            return Result.of("퇴원 뒤 비용: " + sb, new Finding(sb.toString(), src));
        }
        Finding main = new Finding("예상 총비용 " + man(base.estimate()) + ", 실제 부담 " + man(base.net()), src);
        String head = "예상 " + man(base.estimate()) + " · 보험 " + man(base.insuranceTotal()) + (base.supportTotal() > 0 ? " · 지원 " + man(base.supportTotal()) : "")   // 지원금이 없으면 '지원 0만원'을 쓰지 않는다
                + " · 실부담 " + man(base.net());
        return severeNote == null ? Result.of(head, main) : Result.of(head + " (산정특례 반영)", main, severeNote);
    }

    // =====================================================================
    // 행정
    // =====================================================================

    /** 지원 제도: 규칙표에서 이번 사고에 맞는 것만 */
    Result supportPrograms(Incident inc) {
        Set<String> flags = new HashSet<>();
        if (inc.admitted()) flags.add("admitted");
        if (inc.dischargeDate() != null) flags.add("discharge");
        flags.add(inc.type().name().toLowerCase());
        List<Finding> f = new ArrayList<>();
        List<Support> list = new ArrayList<>();
        for (Rules.SupportRule r : Rules.get().support()) {
            boolean ok = r.when().stream().anyMatch(flags::contains);
            if (!ok) continue;
            if (r.id().equals("LTC_GRADE") && com.meonjeobom.incident.AdminForms.graded(inc.health)) continue; // 이미 등급이 있음
            var svc = welfare == null ? Optional.<com.meonjeobom.incident.data.Welfare.Service>empty() : welfare.find(r.welfare());
            Source src = svc.map(s -> Source.of("복지로 · 한국사회보장정보원 중앙부처복지서비스 · " + s.name() + " (" + s.id() + ")")).orElse(Source.of(r.source()));
            String money = r.amount() > 0 ? " · " + man(r.amount()) : r.limit() > 0 ? " · " + man(r.limit()) + " 한도" : "";
            f.add(new Finding(r.name() + money + " · " + r.timing() + " · " + r.status(), src));
            list.add(new Support(r.id(), r.name(), r.amount(), r.status(), r.timing(), src));
            if (r.id().equals("SEVERE_SPECIAL")) inc.memo("severeSpecial", true);
        }
        inc.memo("support", List.copyOf(list));
        String headline = f.isEmpty() ? "해당하는 지원 제도를 찾지 못했어요" : "받을 수 있는 지원 제도 " + f.size() + "개를 찾았어요 · 신청은 가족이 해요";
        // 계획서 할 일 7: 입원 준비물 (지원 제도 개수에는 세지 않음)
        if (inc.admitted() && inc.dischargeDate() == null)
            f.add(new Finding("입원 준비물 · 신분증, 드시는 약과 약 봉투, 보험증권 사진, 실내화·세면도구·속옷, 보호자 연락처 메모", Source.of("입원 준비물 체크리스트 (병원 공통 안내)")));
        return new Result(headline, f);
    }

    /**
     * 간병 길 (계획서 사례 ③ "24시간 붙어 있을 간병인을 구하는 건 하늘의 별 따기"):
     * 1) 입원한 병원에 간호·간병통합서비스 병동 요청 2) 돌봄 공백이면 긴급돌봄 지원사업 3) 그래도 필요하면 개인 간병인 (요청 조건은 초안으로, 이름·연락처 없이).
     * 간병비 분담은 비용·중재 에이전트가 이어서 한다.
     */
    // ---------- 간호·간병통합서비스 운영 병원 (계획서 표 8 ③ 행정) ----------

    private static String nurseNorm(String s) {
        return s == null ? "" : s.replaceAll("\\(.*?\\)", "").replaceAll("의료법인|재단법인|학교법인|사단법인|사회복지법인|\\s", "");
    }

    /** 공단 운영기관 현황(서울)에서 이 병원을 찾는다. 이름 표기가 달라도(법인명·띄어쓰기) 맞춘다 */
    public Optional<com.fasterxml.jackson.databind.JsonNode> nursingOf(String hospital) {
        String h = nurseNorm(hospital);
        if (h.length() < 3) return Optional.empty();
        try {
            for (var it : geo.file("nursing").path("items")) {
                String n = nurseNorm(it.path("name").asText());
                if (n.equals(h) || n.contains(h) || h.contains(n)) return Optional.of(it);
            }
        } catch (IllegalStateException e) { return Optional.empty(); }
        return Optional.empty();
    }

    String nursingSource() {
        try { return geo.sourceOf("nursing"); } catch (IllegalStateException e) { return "국민건강보험공단 간호·간병통합서비스"; }
    }

    /** 정한 병원이 운영 병원이면 병동·병상, 아니면(또는 아직 안 정했으면) 가까운 운영 병원 3곳 */
    public String nursingLine(Incident inc, String hospital) {
        if (hospital != null) {
            var hit = nursingOf(hospital);
            if (hit.isPresent()) return com.meonjeobom.incident.Ko.eunNeun(hospital) + " 간호·간병통합서비스 운영 병원 (병동 " + hit.get().path("wards").asInt()
                    + "개 · " + hit.get().path("beds").asInt() + "병상) → 입원할 때 통합 병동을 요청하세요";
        }
        List<Place> near;
        try { near = geo.nearest("nursing", inc.senior.lat(), inc.senior.lng(), 3); } catch (IllegalStateException e) { near = List.of(); }
        String list = near.stream().map(p -> com.meonjeobom.incident.Ko.shortName(p.name()) + " " + p.km() + "km·" + p.raw().path("beds").asInt() + "병상")
                .reduce((a, b) -> a + ", " + b).orElse("공단 누리집 '간호·간병통합서비스 병원'에서 찾기");
        return (hospital == null ? "" : com.meonjeobom.incident.Ko.eunNeun(hospital) + " 운영 목록에 없어요 · ") + "가까운 운영 병원 " + list;
    }

    Result caregiverPlan(Incident inc) {
        if (!inc.admitted()) return Result.none();
        String hospital = inc.first() != null && inc.first().chosen() != null ? inc.first().chosen() : inc.hospital();
        List<Finding> f = new ArrayList<>();
        f.add(new Finding("① 간호·간병통합서비스 병동 · 보호자·개인 간병인 없이 간호 인력이 간병까지 · " + nursingLine(inc, hospital)
                + " · 의사 의견서와 동의서로 요청 (신청서 초안 있음)", Source.of(nursingSource())));
        var svc = welfare == null ? Optional.<com.meonjeobom.incident.data.Welfare.Service>empty() : welfare.find("WLF00005442");
        f.add(new Finding("② 긴급돌봄 지원사업 · 갑작스러운 입원·부상으로 돌봄 공백이 생기면 · 소득 제한 없이 본인부담 차등 · 지역마다 시행 여부가 달라 행정복지센터에 먼저 문의",
                svc.map(x -> Source.of("복지로 · 한국사회보장정보원 중앙부처복지서비스 · " + x.name() + " (" + x.id() + ")")).orElse(Source.of("보건복지부 긴급돌봄 지원사업"))));
        String days = inc.type() == IncidentType.FRACTURE ? "수술 뒤 거동이 어려운 동안" : "입원 기간";
        f.add(new Finding("③ 개인 간병인 요청 조건 초안 · " + days + " · 하루 24시간 또는 낮/밤 나눠서 · 낙상 주의·화장실 이동 도움 필요 · 이름·연락처는 가족이 직접 전달",
                Source.of("행정 에이전트 간병 요청 초안")));
        inc.memo("caregiverPlan", true);
        return new Result("간병 길 3가지를 정리했어요 · 먼저 " + (hospital == null ? "병원" : hospital) + "에 간호·간병통합 병동을 요청해요", f);
    }

    /** 장기요양 등급 안내 + 가까운 A등급 기관 */
    /** 심리고립 행정: 노인맞춤돌봄 신청 준비와 단계 (incident/CustomCare) */
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.CustomCare customCare;

    /** 행정: 신청이 필요한 제도마다 신청서 초안 (칸은 코드가, 주민번호·계좌는 가족이 직접) */
    Result draftForms(Incident inc) {
        var forms = com.meonjeobom.incident.AdminForms.applicable(inc);
        if (forms.isEmpty()) return Result.none();
        String names = String.join("·", forms.stream().map(t -> t.title().replace(" 신청서", "")).toList());
        int before = inc.memo("formsN") instanceof Number n ? n.intValue() : 0;
        inc.memo("formsN", forms.size());
        if (before > 0 && forms.size() > before)   // 퇴원 날짜가 정해져 늘어난 신청서 (신청서 화면 숫자와 맞춤)
            return new Result("퇴원 날짜에 맞춰 신청서 초안 " + (forms.size() - before) + "개를 더 만들었어요 · 모두 " + forms.size() + "개 · 제출은 가족이 해요",
                    List.of(new Finding("신청서 초안 " + forms.size() + "개 · " + names + " · 아는 칸은 채워 두고 주민번호·계좌는 비워 뒀어요", Source.of("행정 에이전트 신청서 초안"))));
        return new Result("신청서 초안 " + forms.size() + "개를 만들었어요 · 제출은 가족이 해요",
                List.of(new Finding("신청서 초안 " + forms.size() + "개 · " + names + " · 아는 칸은 채워 두고 주민번호·계좌는 비워 뒀어요", Source.of("행정 에이전트 신청서 초안"))));
    }

    Result ltcGrade(Incident inc) {
        // 이미 등급이 있으면 신청이 아니라 바로 쓰는 길을 안내한다
        if (com.meonjeobom.incident.AdminForms.graded(inc.health)) {
            String g = inc.health.careGrade();
            List<Place> near = geo.nearest("ltc", inc.senior.lat(), inc.senior.lng(), 2, it -> "A".equals(it.path("grade").asText()));
            List<Finding> f = new ArrayList<>();
            f.add(new Finding("장기요양 " + g + "이 있어요 · 방문요양·방문간호·복지용구를 15% 부담으로 바로 쓸 수 있어요 · 퇴원 전에 이용 기관에 연락",
                    Source.of("국민건강보험공단 노인장기요양보험")));
            for (Place p : near) f.add(new Finding("평가 A등급 기관 · " + p.name() + " " + p.km() + "km", Source.of("장기요양기관 평가등급")));
            return new Result("장기요양 " + g + " · 재가급여 이용을 안내했어요", f);
        }
        if ("신청 중".equals(inc.health == null ? null : inc.health.careGrade()))
            return new Result("장기요양 등급 신청 중이에요 · 공단 방문조사 날짜를 확인해요",
                    List.of(new Finding("결정까지 약 30일 · 퇴원이 먼저면 퇴원환자 단기 집중 돌봄으로 그 사이를 메워요", Source.of("국민건강보험공단 노인장기요양보험"))));
        List<Place> best = geo.nearest("ltc", inc.senior.lat(), inc.senior.lng(), 2, it -> "A".equals(it.path("grade").asText()));
        List<Finding> f = new ArrayList<>();
        f.add(new Finding("장기요양 등급을 받으면 방문요양·방문간호·복지용구를 15% 부담으로 써요 · 퇴원 전 신청 권장",
                Source.of("국민건강보험공단 노인장기요양보험")));
        for (Place p : best) f.add(new Finding("평가 A등급 기관 · " + p.name() + " " + p.km() + "km", Source.of("장기요양기관 평가등급")));
        return new Result("장기요양 등급 신청을 준비했어요 · 가까운 A등급 기관 " + best.size() + "곳", f);
    }

    // =====================================================================
    // 치료·회복
    // =====================================================================

    Result compareHospitals(Incident inc) {
        First first = inc.first();
        List<Finding> f = new ArrayList<>();
        if (first != null) for (FirstItem it : first.items()) f.add(new Finding("입원 후보 · " + it.name() + " · " + it.detail(), it.source()));
        if (f.isEmpty()) return Result.of("입원할 병원을 정하면 다시 비교해 드려요");
        return new Result("입원 병원 " + f.size() + "곳 비교", f);
    }

    /** 복용약 확인: 수술 전 꼭 알릴 약, 넘어지기 쉬운 약 (건강 공유에 동의했을 때만) */
    Result durElderly(Incident inc) {
        if (!inc.consent.health()) return Result.none();
        List<Finding> f = new ArrayList<>();
        for (String m : inc.health.medicines()) {
            if (containsAny(m, "아스피린", "와파린", "클로피도그렐", "플라빅스")) {
                String name = m.split(" ")[0];
                inc.memo("medCard", name + "을 드시고 있어요. 수술 전 의료진에게 먼저 말해 주세요.");
                f.add(new Finding(name + " 복용 중 · 수술 전 의료진에게 꼭 알리기", Source.of("가족이 등록한 건강 정보")));
            }
        }
        // 식약처 DUR: 노인주의 성분(내려받아 둔 목록) + 병용금기(키가 있으면 API)
        var check = medications.check(inc.health.medicines());
        Source dur = Source.of("DUR · " + check.source());
        for (var c : check.pairs()) f.add(new Finding(c.a() + " + " + c.b() + " · 함께 드시면 안 되는 조합 · " + c.why(), dur));
        for (var c : check.elderly()) f.add(new Finding(c.med() + " · 노인주의(" + c.ingredient() + ") · " + c.why() + " · 다음 진료 때 여쭤보세요", dur));
        for (String a : inc.health.allergies()) f.add(new Finding(a + " 알레르기 · 병원에 전하기", Source.of("가족이 등록한 건강 정보")));
        return new Result(null, f);
    }

    /** 재택의료·통합돌봄 자원. 골절·급성 퇴원 때는 회복 장소 권고도 낸다 */
    Result homecareCenters(Incident inc) {
        List<Finding> f = new ArrayList<>();
        String file = inc.type() == IncidentType.ISOLATION ? "mental" : "homecare";
        for (Place p : geo.nearest(file, inc.senior.lat(), inc.senior.lng(), 3))
            f.add(new Finding((file.equals("mental") ? "정신건강 기관 · " : "재택의료센터 · ") + p.name() + " " + p.km() + "km", Source.of(geo.sourceOf(file))));
        if (inc.dischargeDate() != null && inc.type().admitted) {
            // 급성통증(뇌·심장)은 요양병원 재활, 골절은 요양병원 (비용 에이전트의 선택지와 같은 이름)
            String place = inc.type() == IncidentType.ACUTE ? "요양병원 재활" : "요양병원";
            inc.memo("recommendLocation", "요양병원"); // 간병인 일당 '요양병원 제외' 약관 충돌 검사는 입원형 회복 시설 기준
            f.add(0, new Finding("퇴원 후 4주는 재활이 집중돼야 해서 " + place + " 회복을 권해요",
                    Source.of(inc.type() == IncidentType.ACUTE ? "치료·회복 규칙 (급성기 뒤 재활 기간)" : "치료·회복 규칙 (골절 후 재활 기간)")));
            return new Result("퇴원 후 회복은 " + place + "을 권해요 · 집에서 하면 " + (inc.type() == IncidentType.ACUTE ? "외래 재활" : "방문 재활") + "이 필요해요", f);
        }
        return new Result("집 근처에서 도움받을 수 있는 곳 " + f.size() + "곳", f);
    }

    /**
     * 퇴원 뒤 재활 연결 (계획서 할 일 21 · 회복 관리 화면의 연계 기관).
     * 기관: 복지부 지정 회복기 재활의료기관 가까운 2곳 + 집 근처 재택의료·가정간호 1곳 + 방문간호 1곳 (static/data/rehab.json).
     * 일정: 가족이 결정 카드에서 장소를 고르기 전엔 두 길을 함께 보여 주고, 고르면 그 길로 짠다 (숫자·문장은 코드 템플릿).
     */
    Result rehabPlan(Incident inc) {
        Double lat = inc.senior.lat(), lng = inc.senior.lng();
        List<FirstItem> places = new ArrayList<>();
        List<Place> hosp = geo.nearest("rehab", lat, lng, 2, n -> n.path("kind").asText().contains("회복기"));
        List<Place> home = geo.nearest("rehab", lat, lng, 1, n -> !n.path("kind").asText().contains("회복기")
                && (n.path("kind").asText().contains("재택의료") || n.path("kind").asText().contains("가정간호")));
        List<Place> visit = geo.nearest("rehab", lat, lng, 1, n -> n.path("kind").asText().equals("방문간호"));
        for (Place p : hosp) places.add(rehabItem(p));
        for (Place p : home) places.add(rehabItem(p));
        for (Place p : visit) places.add(rehabItem(p));
        if (hosp.isEmpty()) return Result.of("가까운 재활 기관을 찾지 못했어요 · 퇴원하는 병원 사회복지팀에 물어봐 주세요");

        String chosen = inc.memoText("decidedLocation");
        Place h1 = hosp.get(0);
        String homeLine = (home.isEmpty() ? "" : home.get(0).name() + " (" + home.get(0).raw().path("kind").asText() + ")")
                + (visit.isEmpty() ? "" : (home.isEmpty() ? "" : " · ") + visit.get(0).name() + " (방문간호)");
        String apply = "퇴원 뒤 14일 안 · 주민센터 통합돌봄 상담 (퇴원 환자 돌봄 연결)";
        String watch = "5~12주 · AI 안부전화로 걷기·식사·약 경과 확인";
        List<String> roadmap;
        if (chosen == null) {
            roadmap = List.of("가족이 고르면 일정이 정해져요 · 입원 재활이면 " + h1.name() + ", 집이면 " + h1.name() + " 외래" + (homeLine.isEmpty() ? "" : "와 " + homeLine),
                    apply);
        } else if (chosen.contains("집")) {
            roadmap = List.of("1~4주 · " + h1.name() + " 외래 재활 · 가족 동행 (차로 " + minutes(h1.km()) + "분)",
                    homeLine.isEmpty() ? "집에서 · 가까운 방문 재활은 통합돌봄 상담에서 연결" : "집에서 · " + homeLine,
                    apply, watch);
        } else {
            roadmap = List.of("1~4주 · 입원 재활 · 회복기 재활의료기관 " + h1.name() + " (복지부 지정 · " + h1.km() + "km)",
                    "5주부터 · 집으로" + (homeLine.isEmpty() ? "" : " · " + homeLine),
                    apply, watch);
        }
        inc.memo("rehab", new Rehab(chosen, List.copyOf(places), roadmap));
        List<Finding> f = new ArrayList<>();
        for (FirstItem it : places) f.add(new Finding(it.name() + " · " + it.detail(), it.source()));
        if (chosen == null) return new Result("재활 기관 " + places.size() + "곳을 찾았어요 · 퇴원 뒤 장소를 고르면 일정을 짜요", f);
        return new Result("재활 일정을 짰어요 · " + roadmap.get(0), f);
    }

    private static long minutes(double km) { return Math.max(3, Math.round(km * 4 + 1)); }

    private static FirstItem rehabItem(Place p) {
        String src = p.raw().path("source").asText("재활 기관");
        return new FirstItem(p.name(), p.raw().path("kind").asText() + " · " + (p.gu() == null ? "" : p.gu() + " · ") + p.km() + "km",
                p.lat(), p.lng(), p.tel() == null || p.tel().isBlank() ? null : p.tel(), Source.of(src));
    }

    // =====================================================================
    // 중재
    // =====================================================================

    Result detectConflicts(Incident inc) {
        var c = ConflictDetector.detect(inc.memoText("recommendLocation"), inc.policies);
        if (c.isEmpty()) { inc.memo("conflict", null); return Result.none(); }
        inc.memo("conflict", c.get().why());
        return new Result("에이전트 의견이 부딪혀요 · 가족이 골라 주세요", List.of(new Finding(c.get().why(),
                Source.of("가족이 올린 보험 캡처 · " + c.get().insurer() + " · 간병인 사용일당 담보"))));
    }

    /** 역할 카드: 가까운 사람은 현장, 먼 사람은 서류·연락. 추천일 뿐 강제가 아니다 */
    Result makeRoles(Incident inc) {
        if (!inc.roles().isEmpty()) return Result.none();
        List<Guardian> near = byDistance(inc);
        if (near.isEmpty()) return Result.of("연결된 가족이 없어요");
        Guardian nearest = near.get(0), farthest = near.get(near.size() - 1), middle = near.size() >= 3 ? near.get(1) : nearest;
        LocalDateTime now = LocalDateTime.now();
        record R(String title, String detail, LocalDateTime due, Guardian who) {}
        List<R> plan = switch (inc.type()) {
            case FRACTURE, ACUTE -> List.of(
                    new R("병원 가서 입원 수속", "신분증·복용약 목록 챙기기", now.plusHours(2), nearest),
                    new R("보험 청구 서류 준비", "진료비 영수증·세부내역서 요청", now.plusDays(7), farthest),
                    new R("이번 주 간병 일정", "간호간병통합 병동이 아니면 간병인이 필요해요", now.plusDays(1), middle));
            case MISSING -> List.of(
                    new R("집 주변·시장 찾기", "자주 다니시는 길부터", now.plusHours(1), nearest),
                    new R("경찰과 연락 유지", "112 신고 뒤 담당 경찰관 연락 받기", now.plusHours(1), farthest),
                    new R("자주 가시던 곳 전화", "경로당·복지관·친구분", now.plusHours(1), middle));
            case COGNITIVE -> List.of(
                    new R("치매안심센터 검진 모시고 가기", "신분증 챙기기 · 무료 선별검사", now.plusDays(7), nearest),
                    new R("장기요양 등급 신청", "공단 지사 또는 온라인", now.plusDays(14), farthest),
                    new R("평소와 달라진 점 적어 두기", "검진 때 의사에게 보여 드려요", now.plusDays(7), middle));
            case ISOLATION -> List.of(
                    new R("이번 주 찾아뵙기", "집 안 상태도 같이 살펴보기", now.plusDays(3), nearest),
                    new R("매일 안부 전화 당번", "요일을 나눠 맡아요", now.plusDays(1), farthest),
                    new R(com.meonjeobom.incident.CustomCare.OFFICE_ROLE, "노인맞춤돌봄 신청 · 어머님이 원하시면 복지관 연결 (아래 카드에서 진행)", now.plusDays(7), middle));
        };
        List<RoleCard> roles = new ArrayList<>();
        for (R r : plan)
            roles.add(new RoleCard(inc.nextId(), r.title(), r.detail(), r.due(), r.who().id(), r.who().name(), null, null, "OPEN", List.of(), null));
        inc.roles(roles);
        // 계획서 할 일 8: 회사 업무 공백 (입원하는 사고만)
        if (inc.type().admitted)
            return Result.of("역할 " + roles.size() + "개 나눔", new Finding("직장에 다니는 자녀 · 가족돌봄휴가 연 10일(무급, 하루 단위) · 길어지면 가족돌봄휴직 연 90일(휴가 포함, 시작 30일 전 신청)",
                    Source.of("남녀고용평등과 일·가정 양립 지원에 관한 법률 제22조의2")));
        return Result.of("역할 " + roles.size() + "개 나눔");
    }

    /** 치료·회복: 예방 에이전트가 '아파요'가 이어진다고 알리면 (PAIN) 외래를 앞당기고 응급 신호를 다시 알린다. 진단하지 않는다 */
    Result painRecheck(Incident inc) {
        Source rec = Source.now("회복 기록 (부모님 앱)");
        List<Finding> f = new ArrayList<>();
        f.add(new Finding("'아파요'가 2일 이어졌어요 → 다음 외래를 기다리지 말고 퇴원한 병원(또는 재활 외래)에 전화해 진료를 앞당기기", rec));
        f.add(new Finding("숨이 차거나 가슴 통증·한쪽 마비·심한 두통이면 기다리지 말고 119", Source.of("응급 안내 규칙")));
        if (inc.consent.health() && !inc.health.medicines().isEmpty())
            f.add(new Finding("최근 바뀐 약이 있으면 부작용일 수 있어요 · 약 점검(DUR)을 다시 했어요", Source.of("가족이 등록한 건강 정보")));
        return new Result("'아파요'가 이어져 외래를 앞당기길 권해요 · 약도 다시 봤어요", f);
    }

    /** 중재: 다른 에이전트가 낸 이벤트(PAIN·HURT)에 맞춰 역할 하나를 더 (이미 있으면 그대로). 가장 가까운 자녀에게 제안 */
    Result followUpRole(Incident inc) {
        String event = String.valueOf(inc.memo("event"));
        record R(String title, String detail, LocalDateTime due) {}
        R r = switch (event) {
            case "PAIN" -> new R("외래 진료 앞당겨 모시고 가기", "'아파요'가 이어졌어요 · 퇴원한 병원에 먼저 전화", LocalDateTime.now().plusDays(1));
            case "HURT" -> new R("병원 가서 입원 수속", "찾은 뒤 다치셨어요 · 신분증·복용약 목록 챙기기", LocalDateTime.now().plusHours(2));
            default -> null;
        };
        if (r == null || inc.roles().stream().anyMatch(x -> x.title().equals(r.title()))) return Result.none();
        List<Guardian> near = byDistance(inc);
        if (near.isEmpty()) return Result.none();
        Guardian who = near.get(0);
        List<RoleCard> roles = new ArrayList<>(inc.roles());
        roles.add(new RoleCard(inc.nextId(), r.title(), r.detail(), r.due(), who.id(), who.name(), null, null, "OPEN", List.of(), null));
        inc.roles(roles);
        return Result.of("역할 하나를 더 나눴어요 · " + r.title() + " → " + who.name() + " 제안");
    }

    private Source welfareSource(String id, String fallback) {
        return (welfare == null ? Optional.<com.meonjeobom.incident.data.Welfare.Service>empty() : welfare.find(id))
                .map(s -> Source.of("복지로 · 한국사회보장정보원 중앙부처복지서비스 · " + s.name() + " (" + s.id() + ")")).orElse(Source.of(fallback));
    }

    /**
     * 비용 (인지장애, 입원 안 함): 치매 검사비·치료관리비 지원을 금액으로. 금액은 규칙표(support.yml)의 한도를 코드가 더한다.
     * 실제 검사비는 병원마다 달라 "지원 한도"만 말한다 (실부담을 지어내지 않는다)
     */
    Result dementiaCost(Incident inc) {
        long exam = 0, monthly = 30_000;
        for (Rules.SupportRule r : Rules.get().support()) if (r.id().equals("DEMENTIA_SUPPORT")) exam = r.limit();
        long year = monthly * 12;
        List<Finding> f = new ArrayList<>();
        f.add(new Finding("치매 선별검사 0원 · 만 60세 이상 치매안심센터 무료", Source.of("중앙치매센터 · 치매안심센터")));
        f.add(new Finding("진단·감별검사비 지원 최대 " + man(exam) + " · 소득 확인 필요 (기준 중위소득 120% 이하)", welfareSource("WLF00005004", "중앙치매센터 · 치매안심센터")));
        f.add(new Finding("치매로 진단받으면 치료관리비 월 " + man(monthly) + " 한도 → 1년이면 최대 " + man(year) + " (약값·진료비 본인부담분)", Source.of("국민건강보험공단 · 중앙치매센터")));
        // 선제적 정산 (계획서 표 8 ①): 검진 전에 1년 비용·지원·가족 부담을 코드가 미리 계산 → 형제 분담안까지 바로
        var plan = Rules.get().cost(IncidentType.COGNITIVE).orElse(null);
        String settle = "";
        if (plan != null) {
            Facts base = CostCalculator.facts(plan.base(), inc.policies, null, false);
            inc.facts(base);
            settle = " · 1년 가족 부담 약 " + man(base.net());
            f.add(new Finding("미리 정산 · 검진부터 1년 예상 " + man(base.estimate()) + " → 실손 " + man(base.insuranceTotal()) + " · 지원 " + man(base.supportTotal())
                    + " → 가족 부담 약 " + man(base.net()) + " · 형제 분담안은 '돈·서류'에서 바로 만들 수 있어요",
                    Source.of("비용 규칙표 (평균 예상값) · 지원은 소득 확인 필요 (기준 중위소득 120% 이하)")));
        }
        f.add(new Finding("실제 검사비는 병원마다 달라요 · 영수증이 오면 지원 한도와 맞춰 다시 볼게요", Source.of("비용 규칙표")));
        return new Result("검사비 지원 최대 " + man(exam) + " · 진단 뒤 치료관리비 1년 최대 " + man(year) + settle + " (소득 확인 필요)", f);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.recovery.BrainTraining brain;

    /** 치료·회복 (인지장애): 두뇌 체조 하루 3문제를 켜고, 기록이 있으면 점수 추세를 (코드 채점, 진단 아님) */
    Result brainPlan(Incident inc) {
        List<Finding> f = new ArrayList<>();
        Source src = Source.of("함께이음 두뇌 체조 (코드가 문제·채점)");
        f.add(new Finding("두뇌 체조 하루 3문제 · 날짜 감각·셈·낱말 분류 · 부모님 앱 '두뇌 체조'에서 · 점수는 가족 회복 탭에", src));
        if (brain == null) return new Result("두뇌 체조(하루 3문제)를 켰어요", f);
        var r = brain.report(inc.senior.id(), 7);
        if (!r.days().isEmpty()) {
            // 사고를 열기 전 기록이다 (사고 칸 제목에 추세를 쓰면 막 연 사고에 결과가 있는 것처럼 읽힘)
            f.add(new Finding("사고 전 기록 · 최근 7일 " + r.days().size() + "번 · 평균 " + r.average() + "/3점 · " + r.trend(), src));
            if (r.flag() != null) f.add(new Finding(r.flag(), Source.of("중앙치매센터 · 치매안심센터")));
        }
        f.add(new Finding("점수는 진단이 아니에요 · 매일 하는 습관이 목적이에요", src));
        return new Result("두뇌 체조(하루 3문제)를 켰어요 · 점수 추세는 회복 탭에서 매주 볼 수 있어요", f);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.IsolationSupport isolationSupport;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.SocialMatch socialMatch;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.IsolationWatch isolationWatch;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.CognitiveTrend cognitiveTrend;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.PrecursorTrend precursorTrend;

    /** 비용 (심리고립): 고독사 예방·사회활동에 쓸 수 있는 정부 지원을 복지로 서비스로 (계획서 표 8 ⑤). 금액이 없는 서비스라 이름·대상만 */
    Result voucherGuide(Incident inc) {
        if (isolationSupport != null && inc.type() == IncidentType.ISOLATION) return isolationSupport.guide(inc);
        record V(String id, String name, String what) {}
        List<V> list = List.of(
                new V("WLF00003191", "노인맞춤돌봄서비스", "안부 확인·생활 지원·사회 참여 프로그램"),
                new V("WLF00001093", "독거노인·장애인 응급안전안심서비스", "집 안 활동·화재 감지기로 응급 알림"),
                new V("WLF00000072", "에너지바우처", "겨울 난방비 (취약계층)"),
                new V("WLF00001155", "노인일자리 및 사회활동 지원사업", "용돈과 함께 바깥 활동·사람 만남"));
        List<Finding> f = new ArrayList<>();
        for (V v : list) f.add(new Finding(v.name() + " · " + v.what() + " · 자격 확인 필요", welfareSource(v.id(), "보건복지부")));
        return new Result("고립 예방에 쓸 수 있는 정부 지원 " + list.size() + "가지 · 주민센터에서 한 번에 물어보세요", f);
    }

    /** 치료·회복 (심리고립): 같은 구의 고립가구 전담·안부확인·마음건강 프로그램 (통합돌봄 서비스 자원) */
    Result socialPrograms(Incident inc) {
        String[] keys = {"고립", "고독사", "안부", "마음건강", "마음 투자", "우울", "말벗", "사회복지관"};
        List<Finding> f = new ArrayList<>();
        for (JsonNode it : geo.file("care").path("items")) {
            if (!it.path("gu").asText().equals(inc.senior.gu())) continue;
            for (JsonNode s : it.path("services")) {
                String p = s.path("program").asText();
                if (Arrays.stream(keys).anyMatch(p::contains)) {
                    f.add(new Finding(p.strip() + " · " + it.path("name").asText() + (it.path("tel").asText().isBlank() ? "" : " ☎ " + it.path("tel").asText()), Source.of(geo.sourceOf("care"))));
                    break;
                }
            }
            if (f.size() >= 4) break;
        }
        if (f.isEmpty()) return Result.of("가까운 복지관 프로그램은 주민센터에서 함께 찾아요");
        return new Result(inc.senior.gu() + " 고립·안부·마음건강 프로그램 " + f.size() + "곳을 찾았어요", f);
    }

    /** 치료·회복 (실종 뒤): 놀란 마음 돌보기. 진단하지 않고 상담 연결만 (가까운 정신건강 기관·치매안심센터) */
    Result afterFoundCare(Incident inc) {
        List<Finding> f = new ArrayList<>();
        Source mental = Source.of(geo.sourceOf("mental"));
        // 1순위: 어머님 구의 기초정신건강복지센터 (무료 지역사회 상담). 구에 없으면 가장 가까운 곳
        String gu = inc.senior.gu();
        Place center = geo.nearest("mental", inc.senior.lat(), inc.senior.lng(), 1,
                it -> "기초정신건강복지센터".equals(it.path("kind").asText()) && (gu == null || gu.equals(it.path("gu").asText()))).stream().findFirst()
                .or(() -> geo.nearest("mental", inc.senior.lat(), inc.senior.lng(), 1, it -> "기초정신건강복지센터".equals(it.path("kind").asText())).stream().findFirst())
                .orElse(null);
        String centerName = center == null ? null : (center.gu() == null ? "" : center.gu() + " ") + "정신건강복지센터";
        if (center != null) {
            String web = center.raw().path("web").asText("");
            f.add(new Finding("지역사회 상담 · " + centerName + " (" + center.name() + " 운영) " + center.km() + "km · 무료 상담·방문 상담" + (web.isBlank() ? "" : " · " + web), mental));
        }
        boolean dementia = inc.health != null && inc.health.conditions().stream().anyMatch(c -> c.contains("치매") || c.contains("알츠하이머") || c.contains("인지"));
        for (Place p : geo.nearest("dementia", inc.senior.lat(), inc.senior.lng(), 1))
            f.add(new Finding("치매안심센터 · " + p.name() + (dementia ? " · 가족 상담·헤아림 가족교실도 함께" : " · 길을 잃으신 일이 처음이면 검진도 함께"), Source.of("중앙치매센터 치매안심센터 현황")));
        f.add(new Finding("상담이 길어지면 정신건강 심리상담 바우처사업 · 문의 129", Source.of("중앙부처 복지서비스 WLF00005567")));
        boolean checking = moodCheck != null;
        if (checking) {
            moodCheck.start(inc.senior.id(), inc.id, centerName);
            f.add(new Finding("마음 체크 · 2주 동안 말벗 봄이가 하루 한 번 평소 안부처럼 여쭤요 (잠·식사·기분 · 그날 일은 묻지 않아요) · 힘든 날이 이어지면 상담 연결을 권해요 · 진단 아님",
                    Source.of("치료·회복 규칙 (실종 뒤 마음 돌보기)")));
        }
        return new Result("많이 놀라셨을 수 있어요 · " + (centerName == null ? "가까운 상담 기관" : centerName) + "을 이어 뒀어요" + (checking ? " · 2주 마음 체크" : ""), f);
    }

    /** 돌발 행동 대처 카드 (상황, 할 일). 일반 대처 요령이고 의학 판단이 아니다 */
    public static final List<String[]> GUIDE_CARDS = List.of(
            new String[]{"공격적인 말·행동", "맞서거나 바로잡지 않기 · 낮은 목소리로 짧게 · 한 걸음 물러나 위험한 물건 치우기 · 누가 다칠 것 같으면 112·119"},
            new String[]{"환각·의심 (누가 훔쳐 갔다)", "사실을 따지기 전에 마음부터 받아 주기 \"많이 놀라셨죠\" · 같이 찾아보기 · 며칠 사이 갑자기 생겼으면 섬망일 수 있어 진료"},
            new String[]{"집 밖으로 나가려 하실 때", "막기보다 같이 걷기 · 현관 알림·배회감지기 · 지문 사전등록 · 길을 잃으시면 바로 112"},
            new String[]{"같은 질문을 되풀이하실 때", "처음 듣는 것처럼 짧게 답하기 · 달력·메모로 눈에 보이게 · 다그치면 더 불안해하세요"},
            new String[]{"가족 마음", "나를 몰라보셔도 병 때문이에요 · 혼자 감당하지 말고 1899-9988(24시간)에서 가족 상담"});

    /** 중재 (인지장애): 돌발 행동 대처 카드를 형제 모두에게 같은 내용으로 (중재 줄은 가족 모두에게 푸시된다). 누가 먼저 가도 같은 방법으로 */
    Result shareGuide(Incident inc) {
        Source src = Source.of("일반 대처 요령 (중앙치매센터 치매상담콜센터 안내를 요약)");
        List<Finding> f = new ArrayList<>();
        for (String[] c : GUIDE_CARDS) f.add(new Finding("대처 카드 · " + c[0] + " · " + c[1], src));
        return new Result("돌발 행동 대처 카드 " + (GUIDE_CARDS.size() - 1) + "장을 형제 모두에게 보냈어요 · 공격성·환각·배회·같은 질문 · 누가 먼저 가도 같은 방법으로", f);
    }

    /** 중재 (심리고립): 효도 알림. 매일 저녁 그날 당번 자녀에게 '안부 전화 드릴 차례' 푸시 (형제가 돌아가며) */
    Result hyodoPlan(Incident inc) {
        if (inc.family.isEmpty()) return Result.none();
        inc.memo("hyodo", true);
        String order = String.join(" → ", inc.family.stream().map(Guardian::name).toList());
        return Result.of("효도 알림을 켰어요 · 매일 저녁 7시에 그날 당번에게 '안부 전화 드릴 차례' 알림 (" + order + " 순서)",
                new Finding("효도 알림 · 매일 19시 · 형제가 돌아가며 · 통화하면 안부전화 기록에 남아요", Source.of("중재 에이전트 효도 알림")));
    }

    /** 결정 카드: 퇴원 뒤 선택지를 비용과 함께 */
    Result makeDecisions(Incident inc) {
        var plan = Rules.get().cost(inc.type()).orElse(null);
        @SuppressWarnings("unchecked")
        Map<String, Facts> facts = (Map<String, Facts>) inc.memo("optionFacts");
        if (plan == null || facts == null || plan.options().isEmpty()) return Result.none();
        if (inc.decisions().stream().anyMatch(d -> d.question().equals(plan.question()))) return Result.none();
        String conflict = inc.memoText("conflict");
        List<Option> options = new ArrayList<>();
        for (Rules.CostOption o : plan.options()) {
            Facts f = facts.get(o.key());
            List<String> notes = new ArrayList<>(o.notes());
            List<Source> sources = new ArrayList<>();
            for (Covered c : f.insurance()) {
                if (c.note() == null) continue;
                boolean careDay = CoverageTagger.tags(c.coverage()).contains(CoverageTagger.CARE_DAY);
                if (careDay && c.amount() == 0) { notes.add(0, "간병인 일당 보장 안 됨"); sources.add(Source.of("가족이 올린 보험 캡처 · " + c.insurer() + " · 간병인 사용일당 담보")); }
                else if (careDay) { notes.add(0, "간병인 일당 " + c.note() + " 보장"); sources.add(Source.of("가족이 올린 보험 캡처 · " + c.insurer() + " · 간병인 사용일당 담보")); }
            }
            for (Support s : f.support()) sources.add(new Source(s.source().label() + " · " + s.name(), null));
            options.add(new Option(o.key(), o.title(), f.net(), "실부담 약 " + man(f.net()), List.copyOf(notes), List.copyOf(sources)));
        }
        Map<Long, String> votes = new LinkedHashMap<>();
        inc.family.forEach(g -> votes.put(g.id(), null));
        inc.addDecision(new DecisionCard(inc.nextId(), plan.question(),
                conflict != null ? conflict : "선택지마다 드는 비용과 필요한 일이 달라요. 가족이 같이 골라 주세요.", List.copyOf(options), votes, "OPEN", null));
        inc.stage(Stage.DECIDING);
        return Result.of("결정이 필요해요 · " + plan.question());
    }

    /** 마감: 누가 언제까지. 역할을 맡은 사람이 그 일의 마감도 맡는다 */
    Result makeDeadlines(Incident inc) {
        if (inc.type() == IncidentType.COGNITIVE) return cognitiveDeadlines(inc);
        if (inc.type() == IncidentType.MISSING) return missingDeadlines(inc);
        if (inc.type() == IncidentType.ISOLATION) return isolationDeadlines(inc);
        if (!inc.type().admitted) return Result.none();
        Map<String, Boolean> wasDone = new HashMap<>();
        inc.deadlines().forEach(d -> wasDone.put(d.title(), d.done()));
        List<RoleCard> roles = inc.roles();
        Long admit = ownerOf(roles, 0), papers = ownerOf(roles, 1), care = ownerOf(roles, 2);
        LocalDate opened = inc.openedAt.toLocalDate(), out = inc.dischargeDate();
        List<Deadline> list = new ArrayList<>();
        list.add(deadline(inc, "입원 수속", opened, null, admit, wasDone, Source.of("역할 카드")));
        if (out != null) {
            list.add(deadline(inc, "장기요양 등급 신청 (퇴원 전)", out.minusDays(1), null, care, wasDone, Source.of("국민건강보험공단 노인장기요양보험")));
            list.add(deadline(inc, "퇴원 · 집 간병인 시작", out, null, care, wasDone, Source.of("퇴원 통보")));
            list.add(deadline(inc, "퇴원환자 단기집중서비스 신청 (주민센터)", out.plusDays(14), "퇴원 후 14일 이내", care, wasDone,
                    Source.of("보건복지부 노인맞춤돌봄 퇴원환자 단기집중서비스 (영양·가사·동행 1개월, 기초생활·차상위·기초연금 독거·고령부부)")));
        }
        list.add(deadline(inc, "실손 보험금 청구", opened.plusYears(3), null, papers, wasDone, Source.of("상법 · 보험금 청구 3년")));
        inc.deadlines(list);
        return Result.of("마감 " + list.size() + "개를 정리했어요");
    }

    /**
     * 중재 (계획서 표 8 ② "형제간 응급 상황 실시간 브리핑으로 정보 소외 및 비난 방지", 사례 ② 해외 출장 중인 자녀).
     * 상황이 바뀔 때마다(병원이 정해짐 · 퇴원 날짜 · 아파요 재확인) 지금 어디 · 누가 무엇을 · 정할 것 · 다음 마감을
     * 한 문단으로 만들어 형제 모두에게 같은 내용으로 보낸다 (중재 줄은 모두에게 푸시). 코드가 상황에서 만들고, 증상 낱말은 넣지 않는다.
     */
    Result briefFamily(Incident inc) {
        int n = (inc.memo("briefs") instanceof Integer i ? i : 0) + 1;
        inc.memo("briefs", n);
        List<String> parts = new ArrayList<>();
        String where = inc.first() != null && inc.first().chosen() != null ? inc.first().chosen() : inc.hospital();
        java.time.format.DateTimeFormatter md = java.time.format.DateTimeFormatter.ofPattern("M월 d일");
        if (inc.type() == IncidentType.COGNITIVE) parts.add("지금 · 인지 변화 신호 · 검진을 정하는 중");
        else if (inc.dischargeDate() != null) parts.add("지금 · " + (where == null ? "" : where + " 입원 중 · ") + inc.dischargeDate().format(md) + " 퇴원 예정");
        else if (where != null) parts.add("지금 · " + where + "에서 진료 중");
        else parts.add("지금 · 병원을 정하는 중");
        List<String> who = new ArrayList<>();
        for (RoleCard r : inc.roles()) {
            if ("DONE".equals(r.state())) continue;
            if (r.assigneeName() != null) who.add(r.assigneeName() + " " + r.title());
            else if (r.suggestedName() != null) who.add(r.title() + "(" + r.suggestedName() + " 답 기다림)");
            else who.add(r.title() + " 맡을 사람 찾는 중");
        }
        if (!who.isEmpty()) parts.add("맡은 일 · " + String.join(", ", who));
        inc.decisions().stream().filter(d -> !"DECIDED".equals(d.state())).findFirst()
                .ifPresent(d -> parts.add("투표 · " + d.question() + " (" + d.votes().values().stream().filter(java.util.Objects::nonNull).count() + "/" + inc.family.size() + "명)"));
        inc.deadlines().stream().filter(d -> !d.done() && d.due() != null).min(Comparator.comparing(Deadline::due))
                .ifPresent(d -> parts.add("다음 마감 · " + d.due().format(md) + " " + d.title()));
        Split sp = inc.split();
        if (sp != null) parts.add("분담안 · " + ("AGREED".equals(sp.state()) ? "모두 동의해 확정" : "동의 " + sp.agreed().size() + "/" + inc.family.size() + "명"));
        String text = "형제 브리핑 " + n + " · " + String.join(" / ", parts);
        Finding f = new Finding("브리핑 · 형제 " + inc.family.size() + "명에게 같은 내용 (" + n + "번째) · 누가 먼저 봐도 같은 정보라 '나만 몰랐다'가 없게",
                Source.of("중재 에이전트 브리핑 (코드가 지금 상황에서 만듦 · 증상은 넣지 않음)"));
        return Result.of(text, f);
    }

    // =====================================================================
    // 예방
    // =====================================================================

    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.recovery.HomeCheck homeCheck;

    /** 예방 (골절): 가족이 채운 집 점검표가 있으면 위험 점수·고칠 곳·도와주는 곳, 없으면 같은 구 주거개선 기관 수 */
    Result homeHazards(Incident inc) {
        if (homeCheck != null) {
            var r = homeCheck.get(inc.senior.id());
            if (!r.answers().isEmpty()) {
                Source src = Source.of("가족이 채운 집 점검표 (코드 점수)" + (r.example() ? " · 시연 예시 답" : ""));
                List<Finding> f = new ArrayList<>();
                for (String fix : r.fixes()) f.add(new Finding("고칠 곳 · " + fix, src));
                for (String h : r.helpers()) f.add(new Finding("도와주는 곳 · " + h, h.startsWith("장기요양") ? Source.of("국민건강보험공단 노인장기요양보험 복지용구") : Source.of(geo.sourceOf("care"))));
                return new Result(r.summary(), f);
            }
        }
        long n = 0;
        for (JsonNode it : geo.file("care").path("items")) {
            if (!it.path("gu").asText().equals(inc.senior.gu())) continue;
            for (JsonNode s : it.path("services")) if (s.path("sub").asText().equals("주거공간개선")) { n++; break; }
        }
        if (n == 0) return Result.none();
        return new Result("집 안 낙상 위험을 고쳐 주는 곳 " + n + "곳", List.of(new Finding(inc.senior.gu() + " 주거공간개선 기관 " + n + "곳 · 화장실 손잡이, 문턱 없애기",
                Source.of("통합돌봄 서비스 자원"))));
    }

    Result accidentSpots(Incident inc) {
        List<Place> spots = geo.nearest("oldman_spots", inc.senior.lat(), inc.senior.lng(), 5).stream().filter(p -> p.km() <= 1.5).toList();
        if (spots.isEmpty()) return Result.none();
        return new Result(null, List.of(new Finding("집 근처 노인 보행사고 잦은 곳 " + spots.size() + "곳 · " + spots.get(0).name(), Source.of("보행노인 사고다발지역"))));
    }

    /** 치료·회복 → 예방: 퇴원 뒤 부모님 앱 '오늘 할 일' 기록(약·몸 상태·재활 운동)을 모아 회복 경과를 본다 */
    Result recoveryWatch(Incident inc) {
        return new Result(null, List.of(new Finding("부모님 앱 '오늘 할 일'의 약·몸 상태·재활 기록으로 매주 회복 경과 리포트를 드려요 · '아파요'는 바로 알려요",
                Source.of("부모님 앱 회복 기록"))));
    }

    Result nextEntrance(Incident inc) {
        String text = switch (inc.type()) {
            case FRACTURE, ACUTE -> "회복 중 같은 말을 반복하시는 등 변화가 보이면 '기억이나 행동이 이상해요'로 바로 넘어가요";
            case MISSING -> "배회가 반복되면 '기억이나 행동이 이상해요'로 이어져요 (치매안심센터 검진)";   // 지문 사전등록은 missingPrevent가 등록 여부를 보고 말한다
            case COGNITIVE -> "길을 잃으신 적이 있다면 지문 사전등록을 해 두세요 · 연락이 안 되면 '어디 계신지 몰라요'로 넘어가요";
            case ISOLATION -> "연락이 다시 끊기면 연락 사다리가 다시 돌아요 · 노인맞춤돌봄 신청으로 정기 안부를 늘려요";
        };
        return new Result("다시 일어나지 않게 할 일을 정리했어요", List.of(new Finding(text, Source.of("다음 입구 규칙"))));
    }

    /** 가장 가까운 119안전센터 (구급차가 어디서 오는지) */
    Result nearestFire(Incident inc) {
        Place p = geo.nearest("fire119", inc.senior.lat(), inc.senior.lng(), 1).stream().findFirst().orElse(null);
        if (p == null) return Result.none();
        inc.memo("nearFire", p.name());
        return new Result(null, List.of(new Finding("가장 가까운 119안전센터 · " + p.name() + " " + p.km() + "km" + (p.tel() == null ? "" : " · " + p.tel()),
                Source.of(geo.sourceOf("fire119")))));
    }

    /** 겨울(12~2월)에만: 집에서 가까운 한파쉼터 2곳과 운영 시간 */
    Result coldShelter(Incident inc) {
        int m = LocalDate.now().getMonthValue();
        if (m > 2 && m < 12) return Result.none();
        List<Finding> f = new ArrayList<>();
        for (Place p : geo.nearest("shelter", inc.senior.lat(), inc.senior.lng(), 2)) {
            String wk = p.raw().path("wkdy").asText("");
            String hours = wk.matches("\\d{4}-\\d{4}") ? " · 평일 " + wk.substring(0, 2) + ":" + wk.substring(2, 4) + "~" + wk.substring(5, 7) + ":" + wk.substring(7) : "";
            f.add(new Finding("한파쉼터 · " + p.name() + " " + p.km() + "km" + hours, Source.of(geo.sourceOf("shelter"))));
        }
        return new Result(null, f);
    }

    /**
     * 실종을 찾은 뒤 예방: 지문 등 사전등록(경찰), 배회감지기(장기요양 복지용구 대여·치매안심센터 보급), 치매인식표.
     * 가까운 지구대와 치매안심센터를 같이 찾아 둔다 (마감에서 씀).
     */
    Result missingPrevent(Incident inc) {
        List<Finding> f = new ArrayList<>();
        Place police = geo.nearest("police", inc.senior.lat(), inc.senior.lng(), 1).stream().findFirst().orElse(null);
        Place center = geo.nearest("dementia", inc.senior.lat(), inc.senior.lng(), 1).stream().findFirst().orElse(null);
        if (police != null) inc.memo("nearPolice", police.name());
        if (center != null) inc.memo("nearDementia", center.name());
        boolean fpDone = missingKit != null && missingKit.fingerprint(inc.senior.id());
        if (fpDone) f.add(new Finding("지문 등 사전등록은 돼 있어요 · 사진이 오래됐거나 연락처가 바뀌었으면 안전Dream 앱이나 지구대에서 고쳐 두세요",
                Source.of("경찰청 안전드림")));
        else f.add(new Finding("지문 등 사전등록: 지문·사진·보호자 연락처를 경찰에 미리 등록해 두면 다시 길을 잃으셨을 때 빨리 찾아요"
                + (police == null ? "" : " · 가까운 " + police.name() + " " + police.km() + "km"), Source.of("경찰청 안전드림 · 보건복지부 치매정책 사업안내")));
        // 평소 범위 (계획서 표 5 ④ 예방: 평소 배회 동선으로 이탈 징후 실시간 감지) · 위치 공유에 동의했을 때만
        if (location != null) {
            var r = location.usual(inc.senior.id());
            if (r.days() > 0)
                f.add(new Finding("평소 범위 · 지난 " + r.days() + "일 위치 기록으로 집에서 " + String.format("%.1f", r.km()) + "km 안 · 이 범위를 벗어나면 낮엔 가족에게 알리고, 밤엔 실종 대응을 먼저 열어요 (예측 AI가 아니라 규칙)",
                        Source.of("위치 공유 기록 (가족만) · " + r.basis())));
        }
        // 연도별 치매환자 사전등록 접수 (경찰청) → 마지막 해와 첫 해 비교
        JsonNode fp = geo.file("missing").path("fingerprint");
        if (fp.size() >= 2) {
            JsonNode first = fp.get(0), last = fp.get(fp.size() - 1);
            f.add(new Finding(last.path("year").asInt() + "년 한 해 치매 어르신 " + String.format("%,d", last.path("dementia").asInt()) + "명이 사전등록을 했어요 ("
                    + first.path("year").asInt() + "년 " + String.format("%,d", first.path("dementia").asInt()) + "명) · 등록은 가까운 지구대·파출소나 안전Dream 앱에서",
                    Source.of(geo.file("missing").path("fingerprintSource").asText("경찰청 지문등 사전등록 접수 현황"))));
        }
        f.add(new Finding("배회감지기(GPS): 장기요양 등급이 있으면 복지용구로 빌릴 수 있어요 (일반 본인부담 15%) · 치매안심센터 무상 보급도 물어보세요",
                Source.of("국민건강보험공단 노인장기요양보험")));
        f.add(new Finding("치매인식표·치매체크 앱" + (center == null ? "" : " · " + center.name() + " " + center.km() + "km"),
                Source.of("중앙치매센터 치매안심센터 현황")));
        return new Result("다시 길을 잃지 않게 할 일을 정리했어요", f);
    }

    /**
     * 실종 비용 (계획서 표 8 ④ 비용: 실종 방지 기기 보급·통신비 지원 연계).
     * 배회감지기 대여금액은 복지용구 품목별 제품안내(공단) 그대로, 본인부담은 코드가 계산한다 (일반 15% · 감경 9%·6% · 기초수급 0%).
     * 등급이 없으면 등급 신청과 치매안심센터 보급 문의로 보낸다. 금액은 가족에게만 (관제는 COST 줄을 지운다).
     */
    Result wanderCost(Incident inc) {
        JsonNode data = geo.file("missing");
        List<Integer> rents = new ArrayList<>();
        for (JsonNode d : data.path("items")) if ("대여".equals(d.path("how").asText()) && d.path("rent").asInt() > 0) rents.add(d.path("rent").asInt());
        if (rents.isEmpty()) return Result.none();
        int lo = java.util.Collections.min(rents), hi = java.util.Collections.max(rents);
        Source price = Source.of(data.path("devicesSource").asText("국민건강보험공단 복지용구 품목별 제품안내"));
        String grade = inc.health == null ? null : inc.health.careGrade();
        boolean graded = com.meonjeobom.incident.AdminForms.graded(inc.health);
        List<Finding> f = new ArrayList<>();
        f.add(new Finding("배회감지기(GPS) 복지용구 대여 " + rents.size() + "개 제품 · 월 " + won(lo) + "~" + won(hi) + " (공단 고시 대여금액)", price));
        String share = "본인부담 일반 15% 월 " + won(pct(lo, 15)) + "~" + won(pct(hi, 15)) + " · 감경 9% " + won(pct(lo, 9)) + "~ · 6% " + won(pct(lo, 6)) + "~ · 기초생활수급 0원";
        String headline;
        if (graded) {
            f.add(new Finding("장기요양 " + grade + " · " + share, Source.of("국민건강보험공단 노인장기요양보험 복지용구")));
            f.add(new Finding("복지용구 사업소에 '배회감지기 대여'라고 말하면 돼요 · 장기요양 인정서만 있으면 바로", Source.of("국민건강보험공단 노인장기요양보험 복지용구")));
            headline = "배회감지기 월 " + won(pct(lo, 15)) + "부터 (본인부담 15%)";
        } else {
            f.add(new Finding(("신청 중".equals(grade) ? "장기요양 등급 결정이 나면 " : "장기요양 등급을 받으면 ") + share, Source.of("국민건강보험공단 노인장기요양보험 복지용구")));
            f.add(new Finding("등급 전에는 전액(월 " + won(lo) + "~) · 구 치매안심센터 무상 보급이 있는지 먼저 물어보세요 (구마다 달라요)", Source.of("보건복지부 치매정책 사업안내")));
            headline = "등급을 받으면 배회감지기 월 " + won(pct(lo, 15)) + "부터";
        }
        // 같은 구에서 실제로 대여해 쓰는 분 수 (공단 등급별 이용자 합계) · 서울 합계와 함께
        String wgu = inc.senior.gu() != null ? inc.senior.gu() : geo.guOf(inc.senior.lat(), inc.senior.lng());
        JsonNode users = data.path("users");
        if (wgu != null && users.has(wgu)) {
            int seoul = 0;
            for (JsonNode u : users) seoul += u.path("total").asInt();
            JsonNode g = users.path(wgu);
            String src = data.path("usersSource").asText("국민건강보험공단 시군구별 배회감지기 대여 이용자 현황");
            f.add(new Finding(wgu + "에서 배회감지기를 대여해 쓰시는 분 " + g.path("total").asInt() + "명 (GPS형 " + g.path("배회감지기(GPS형)").asInt() + " · 매트형 "
                    + g.path("배회감지기(매트형)").asInt() + ") · 서울 전체 " + seoul + "명 · " + src.replaceAll(".*\\((\\d{4})\\).*", "$1") + "년 기준", Source.of(src)));
        }
        Place center = geo.nearest("dementia", inc.senior.lat(), inc.senior.lng(), 1).stream().findFirst().orElse(null);
        if (center != null) f.add(new Finding("보급 문의 · " + center.name() + " " + center.km() + "km", Source.of("중앙치매센터 치매안심센터 현황")));
        f.add(new Finding("휴대폰 위치 공유를 늘 켜 두는 통신비 · 기초연금을 받으시면 이동통신요금감면 대상인지 주민센터·복지로에서 확인 (감면액은 복지로 기준)",
                Source.of("과학기술정보통신부 이동통신요금감면 (복지서비스 WLF00003257)")));
        return new Result(headline, f);
    }

    private static int pct(int won, int p) { return (int) Math.round(won * p / 100.0 / 10) * 10; }

    /** 실종 행정: 어머님 구의 통합관제센터 연계 CCTV 수 (행안부). 영상 확인은 경찰이 관제센터에 요청한다 */
    Result cctvCenter(Incident inc) {
        String gu = inc.senior.gu() != null ? inc.senior.gu() : geo.guOf(inc.senior.lat(), inc.senior.lng());
        JsonNode data = geo.file("missing");
        int n = gu == null ? 0 : data.path("cctv").path(gu).asInt(0);
        if (n == 0) return Result.none();
        return new Result(null, List.of(new Finding(gu + " 통합관제센터 CCTV " + String.format("%,d", n) + "대 · 112 신고 때 \"관제센터 CCTV 확인해 주세요\"라고 요청하세요 (영상은 경찰만 봐요)",
                Source.of(data.path("cctvSource").asText("행정안전부 통합관제센터 CCTV 운영현황")))));
    }

    /** 심리고립: 가족이 노인맞춤돌봄 신청을 맡으면 '주민센터 신청', 선정되면 '생활지원사 첫 방문' */
    Result isolationDeadlines(Incident inc) {
        List<Deadline> list = new ArrayList<>();
        String st = inc.memoText("cc:stage");
        var s = st == null ? null : com.meonjeobom.incident.CustomCare.Stage.valueOf(st);
        if (s == null || s == com.meonjeobom.incident.CustomCare.Stage.PREP) {
            // 아직 신청 전: 주민센터·복지관 담당(제안받은 사람 포함)에게 일주일 안 방문 신청
            var owner = com.meonjeobom.incident.CustomCare.owner(inc);
            String office = inc.memoText("cc:office");
            if (office != null) {
                String t0 = "노인맞춤돌봄 신청 · " + office + " 방문";
                list.add(deadline(inc, t0, LocalDate.now().plusDays(7), null, owner == null ? null : owner.id(), Map.of(t0, false),
                        Source.of("보건복지부 노인맞춤돌봄서비스 (읍면동 신청 → 30일 안 결정)")));
            }
        }
        if (s != null && s != com.meonjeobom.incident.CustomCare.Stage.PREP && s != com.meonjeobom.incident.CustomCare.Stage.USING) {
            Long by = inc.memoText("cc:by") == null ? null : Long.valueOf(inc.memoText("cc:by"));
            String office = inc.memoText("cc:office");
            Source src = Source.of("보건복지부 노인맞춤돌봄서비스 (읍면동 신청 → 30일 안 결정)");
            String t1 = "노인맞춤돌봄 신청 · " + (office == null ? "주민센터" : office) + " 방문";
            list.add(deadline(inc, t1, LocalDate.parse(inc.memoText("cc:applyDate")), null, by,
                    Map.of(t1, s.ordinal() >= com.meonjeobom.incident.CustomCare.Stage.SENT.ordinal()), src));
            if (inc.memoText("cc:visitDate") != null) {
                String t2 = "생활지원사 첫 방문 (가능하면 함께)";
                list.add(deadline(inc, t2, LocalDate.parse(inc.memoText("cc:visitDate")), null, by,
                        Map.of(t2, s == com.meonjeobom.incident.CustomCare.Stage.VISIT), src));
            }
        }
        // 치료·회복: 복지관 연결 (봄이가 여쭤보고 어머님이 좋다고 하신 뒤)
        Source social = Source.of("말벗 봄이 · " + geo.sourceOf("social"));
        for (String[] r : com.meonjeobom.incident.SocialMatch.deadlineRows(inc))
            list.add(deadline(inc, r[0], LocalDate.parse(r[1]), r[2], r[3] == null ? null : Long.valueOf(r[3]), Map.of(r[0], Boolean.parseBoolean(r[4])), social));
        if (list.isEmpty()) return Result.none();
        inc.deadlines(list);
        return Result.of("마감 " + list.size() + "개를 정리했어요");
    }

    /** 실종: 찾은 뒤에만 마감이 생긴다 (지문 사전등록 · 배회감지기 · 검진) */
    Result missingDeadlines(Incident inc) {
        if (inc.memo("nearPolice") == null && inc.memo("nearDementia") == null) return Result.none();
        Map<String, Boolean> wasDone = new HashMap<>();
        inc.deadlines().forEach(d -> wasDone.put(d.title(), d.done()));
        List<Guardian> near = byDistance(inc);
        Long nearest = near.isEmpty() ? null : near.get(0).id(), farthest = near.isEmpty() ? null : near.get(near.size() - 1).id();
        LocalDate today = LocalDate.now();
        List<Deadline> list = new ArrayList<>();
        String police = inc.memoText("nearPolice"), center = inc.memoText("nearDementia");
        if (missingKit == null || !missingKit.fingerprint(inc.senior.id()))   // 이미 돼 있으면 마감으로 내지 않는다
            list.add(deadline(inc, "지문 등 사전등록" + (police == null ? "" : " · " + police), today.plusDays(7), null, nearest, wasDone, Source.of("경찰청 안전드림")));
        list.add(deadline(inc, "배회감지기 신청 문의" + (center == null ? "" : " · " + center), today.plusDays(14), null, farthest, wasDone, Source.of("국민건강보험공단 노인장기요양보험")));
        list.add(deadline(inc, "치매 선별검사 예약 (배회가 처음이면)", today.plusDays(14), null, nearest, wasDone, Source.of("중앙치매센터 · 치매안심센터")));
        inc.deadlines(list);
        return Result.of("마감 " + list.size() + "개를 정리했어요");
    }

    /** 인지장애 '지금 판단' 첫 칸에서 고른 곳이 치매안심센터면 그 이름 (119·상담콜을 고른 건 검진 예약이 아님) */
    public static String cognitiveCenter(Incident inc) {
        String c = inc.first() == null ? null : inc.first().chosen();
        return c == null || c.equals("119") || c.equals("치매상담콜센터") ? null : c;
    }

    /** 인지장애: 예약 전화 → 검진 → (진단이 나오면) 장기요양 등급 신청 */
    Result cognitiveDeadlines(Incident inc) {
        Map<String, Boolean> wasDone = new HashMap<>();
        inc.deadlines().forEach(d -> wasDone.put(d.title(), d.done()));
        List<RoleCard> roles = inc.roles();
        Long visit = ownerOf(roles, 0), ltc = ownerOf(roles, 1);
        LocalDate opened = inc.openedAt.toLocalDate();
        String center = cognitiveCenter(inc);
        Object booked = inc.memo("bookedDate");
        Source src = Source.of("중앙치매센터 · 치매안심센터");
        List<Deadline> list = new ArrayList<>();
        Long booker = inc.memo("bookedBy") instanceof Long b ? b : visit;
        list.add(deadline(inc, "검진 예약 전화" + (center == null ? "" : " · " + center), opened.plusDays(1), null, booker,
                booked != null ? Map.of("검진 예약 전화" + (center == null ? "" : " · " + center), true) : wasDone, src));
        if (booked instanceof LocalDate d)
            list.add(deadline(inc, "치매 선별검사 모시고 가기 · " + center, d, null, visit, wasDone, src));
        list.add(deadline(inc, "장기요양 등급 신청 (진단이 나오면)", opened.plusDays(30), null, ltc, wasDone, Source.of("국민건강보험공단 노인장기요양보험")));
        inc.deadlines(list);
        return Result.of("마감 " + list.size() + "개를 정리했어요");
    }

    // =====================================================================

    private static String firstTitle(Incident inc, String fallback) {
        String t = inc.memoText("firstTitle");
        return t == null ? fallback : t;
    }

    /** 어머님 집에서 가까운 순 (위치를 모르는 사람은 뒤) */
    private static List<Guardian> byDistance(Incident inc) {
        double la = inc.senior.lat() == null ? 37.5636 : inc.senior.lat(), lo = inc.senior.lng() == null ? 126.9976 : inc.senior.lng();
        return inc.family.stream().sorted(Comparator.comparingDouble((Guardian g) ->
                g.lat() == null ? Double.MAX_VALUE : GeoData.km(la, lo, g.lat(), g.lng())).thenComparingLong(Guardian::id)).toList();
    }

    public static double kmFromSenior(Incident inc, Guardian g) {
        if (g.lat() == null) return Double.MAX_VALUE;
        double la = inc.senior.lat() == null ? 37.5636 : inc.senior.lat(), lo = inc.senior.lng() == null ? 126.9976 : inc.senior.lng();
        return GeoData.km(la, lo, g.lat(), g.lng());
    }

    private static Long ownerOf(List<RoleCard> roles, int i) {
        if (i >= roles.size()) return roles.isEmpty() ? null : ownerOf(roles, 0);
        RoleCard r = roles.get(i);
        return r.assignee() != null ? r.assignee() : r.suggested();
    }

    private static Deadline deadline(Incident inc, String title, LocalDate due, String label, Long owner, Map<String, Boolean> wasDone, Source src) {
        String dueLabel = label != null ? label : due.getMonthValue() + "월 " + due.getDayOfMonth() + "일";
        if (due.getYear() > LocalDate.now().getYear() + 1) dueLabel = due.getYear() + "년 " + due.getMonthValue() + "월까지";
        return new Deadline(title, due, dueLabel, owner, inc.nameOf(owner), wasDone.getOrDefault(title, false), src);
    }

    private static boolean containsAny(String s, String... keys) { for (String k : keys) if (s.contains(k)) return true; return false; }
    private static String nullToEmpty(String s) { return s == null ? "" : s; }
}
