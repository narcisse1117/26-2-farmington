package com.meonjeobom.incident.engine;

import com.meonjeobom.incident.Incident;
import com.meonjeobom.incident.Model.Finding;

import java.util.List;

/** 에이전트가 부르는 도구 하나. 데이터 조회·계산은 전부 여기(코드)에서 한다. 결과는 사고 건(공유 상태)에 쓴다 */
public interface Tool {
    Result run(Incident incident);

    /** headline: 에이전트 줄에 보일 한 줄 (없으면 null). findings: 출처가 붙은 사실들 */
    record Result(String headline, List<Finding> findings) {
        public static Result of(String headline, Finding... findings) { return new Result(headline, List.of(findings)); }
        public static Result none() { return new Result(null, List.of()); }
    }
}
