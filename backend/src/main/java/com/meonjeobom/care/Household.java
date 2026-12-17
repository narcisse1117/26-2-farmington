package com.meonjeobom.care;

import lombok.Getter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 관할 가구 한 곳 (어르신 한 분). 주소는 동·통까지만 둔다: 당번에게도 확인 요청과 주소만 간다. */
@Getter
public class Household {
    private final long id;
    private final String name;
    private final String dong;
    private final String address;
    /** 다자녀: 형제가 초대 번호로 들어오면 늘어난다 */
    private final List<Person> guardians;
    /** 맡은 동의 당번. 아직 없으면 {@link #NO_HELPER} */
    private Person helper;
    /** 안부전화 받을 번호. null이면 시연 번호(DEMO_PARENT_PHONE) */
    private String phone;
    /** 집 위치 (자녀가 넣은 주소를 카카오로 바꾼 좌표). 모르면 null. 관제 지도에만 쓴다 */
    private Double lat;
    private Double lng;
    /** 안부전화 시각 ("07:00", "21:00"). 자녀 앱 설정에서 바꾼다 */
    private List<String> callTimes;

    HouseholdState state = HouseholdState.WAITING;
    CallRecord lastCall;
    LocalDateTime updatedAt = LocalDateTime.now();
    /** 이어서 안 받은 안부전화 수 (받으면 0) */
    int missedCalls;
    /** 마지막 활동 신호: 받은 통화, 부모님 앱 버튼 */
    LocalDateTime lastActivity;
    /** '위험' 기록을 이미 남겼는지 (점수가 내려가면 다시 false) */
    boolean dangerNoticed;
    /** 날씨 취약 → 이유 (가입 문진 결과, 예: "난방비 부담") */
    private final Map<Vulnerable, String> vulnerable = new EnumMap<>(Vulnerable.class);

    public Household(long id, String name, String dong, String address, List<Person> guardians, Person helper, String callTime) {
        this.id = id;
        this.name = name;
        this.dong = dong;
        this.address = address;
        this.guardians = new ArrayList<>(guardians);
        this.helper = helper == null ? NO_HELPER : helper;
        this.callTimes = callTime == null || callTime.isBlank() ? List.of() : List.of(callTime.split(","));
    }

    /** 대시보드 표시용: "07:00 · 21:00", 없으면 "시간 정하기 전" */
    public String getCallTime() { return callTimes.isEmpty() ? "시간 정하기 전" : String.join(" · ", callTimes); }

    public List<String> getCallTimes() { return callTimes; }

    void setCallTimes(List<String> times) { this.callTimes = List.copyOf(times); }

    /** 시연 가구 만들 때 쓴다 */
    Household vulnerable(Vulnerable v, String why) {
        vulnerable.put(v, why);
        return this;
    }

    public Map<Vulnerable, String> getVulnerable() { return Map.copyOf(vulnerable); }

    /**
     * 위기정보 (시연용 모의 값). 실제는 한국사회보장정보원 위기가구 발굴 정보(단전·단수·체납 등)인데 개인 단위라 공개되지 않아,
     * 시연 가구에만 "(모의)"를 붙인 가짜 값을 넣는다. 실제 연계는 지자체 복지 담당 권한으로만 가능
     */
    private volatile List<String> crisis = List.of();
    public List<String> getCrisis() { return crisis; }
    public void setCrisis(List<String> c) { this.crisis = c == null ? List.of() : List.copyOf(c); }

    /** 이 특보에 오늘 집중 확인 대상인지 */
    public boolean focus(Weather w) {
        return w != null && w.active() && vulnerable.keySet().stream().anyMatch(v -> v.weather == w.kind());
    }

    /** 예: "한랭 취약(난방비 부담)" */
    String vulnerableLabel(Weather.Kind kind) {
        return vulnerable.entrySet().stream().filter(e -> e.getKey().weather == kind)
                .map(e -> e.getKey().label + (e.getValue() == null ? "" : "(" + e.getValue() + ")"))
                .findFirst().orElse("");
    }

    /** 당번이 아직 없는 동 */
    public static final Person NO_HELPER = new Person(0, "미배정", "당번 없음");

    public List<Person> getGuardians() { return List.copyOf(guardians); }

    public Person getHelper() { return helper; }

    public boolean hasHelper() { return helper.id() != NO_HELPER.id(); }

    public String getPhone() { return phone; }

    public Household at(Double lat, Double lng) {
        this.lat = lat;
        this.lng = lng;
        return this;
    }

    public Household withPhone(String phone) {
        this.phone = phone;
        return this;
    }

    void removeGuardian(long id) { guardians.removeIf(g -> g.id() == id); }

    void addGuardian(Person p) {
        if (guardians.stream().noneMatch(g -> g.id() == p.id())) guardians.add(p);
    }

    void setHelper(Person p) { this.helper = p == null ? NO_HELPER : p; }

    Person guardian(long guardianId) {
        return guardians.stream().filter(g -> g.id() == guardianId).findFirst()
                .orElseThrow(() -> new CareException("이 가구의 자녀가 아님: " + guardianId));
    }
}
