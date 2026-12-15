package com.meonjeobom.care;

import java.time.LocalDateTime;

/** 기록 한 줄. actor 예: "AI 안부전화", "부모님 앱", "자녀 앱 · 김민지", "당번 앱 · 박통장", "규칙" */
public record TimelineEntry(LocalDateTime at, long householdId, Long caseId, String actor, String text) {}
