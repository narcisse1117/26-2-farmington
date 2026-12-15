package com.meonjeobom.care;

import java.time.LocalDateTime;
import java.util.List;

/** AI 안부전화 한 통의 결과. summary와 signals는 통화 AI가 채운다. */
public record CallRecord(LocalDateTime at, boolean answered, String summary, List<String> signals) {}
