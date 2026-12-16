-- 사고·동의·보험·통화 기록처럼 지금까지 메모리에만 두던 상태를 통째로 JSON 으로 저장한다.
-- 서버를 다시 켜거나 배포해도 시연 상태가 남게 하려는 것 (해커톤 범위: 행 단위 테이블 대신 키별 JSON 한 덩어리)
CREATE TABLE app_state (
    state_key  VARCHAR(64) PRIMARY KEY,
    body       TEXT        NOT NULL,
    updated_at TIMESTAMP   NOT NULL
);
