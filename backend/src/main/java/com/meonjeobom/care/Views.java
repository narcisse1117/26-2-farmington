package com.meonjeobom.care;

import java.time.LocalDateTime;
import java.util.List;

/** 앱·대시보드로 내보내는 JSON 모양. 내부 객체를 그대로 내보내지 않는다. */
public final class Views {
    private Views() {}

    public record HouseholdView(long id, String name, String dong, String address,
                                String state, String stateLabel, String callTime,
                                CallRecord lastCall, List<Person> guardians, Person helper,
                                Long openCaseId, LocalDateTime updatedAt,
                                List<String> vulnerable, boolean focus, RiskRule.Risk risk,
                                int missedCalls, LocalDateTime lastActivity, Double lat, Double lng, List<String> crisis) {}

    public record FamilyView(long guardianId, String name, String role, String answer, String answerLabel) {}

    public record CaseView(long id, long householdId, String householdName, String dong, String address,
                           String kind, String kindLabel, String stage, String stageLabel,
                           String result, String resultLabel, LocalDateTime openedAt, LocalDateTime closedAt,
                           List<FamilyView> family, String tryingBy, Person helper, String helperReport, boolean helperDeclined,
                           List<TimelineEntry> timeline, RiskRule.Risk risk, boolean focus, Double lat, Double lng) {}

    /** 자녀 앱 ParentStatus와 같은 모양 (seniorId, name, status, updatedAt) + 추가 항목 */
    public record ParentStatusView(long seniorId, String name, String status, String updatedAt,
                                   String state, CallRecord lastCall, Long openCaseId) {}

    public record Summary(int households, int calledToday, int normal, int concern, int needCheck,
                          int helperOut, int emergency, int openCases, int focus, int danger) {}

    /** 한파·폭염 특보. focusHouseholds = 오늘 집중 확인 가구 수 */
    public record WeatherView(String kind, String kindLabel, String level, String title, boolean active,
                              Double tempC, String source, LocalDateTime at, int focusHouseholds) {}

    public record Snapshot(LocalDateTime now, WeatherView weather, Summary summary, List<HouseholdView> households,
                           List<CaseView> openCases, List<CaseView> closedCases, List<TimelineEntry> log) {}
}
