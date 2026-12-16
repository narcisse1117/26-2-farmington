-- 앱 로그인: 세션 토큰(해시만 저장)과 휴대폰 인증 번호(해시만 저장)
CREATE TABLE app_session (
    token_hash VARCHAR(64) PRIMARY KEY,
    kind       VARCHAR(10) NOT NULL,   -- PHONE 인증만 함 / GUARDIAN 자녀 / SENIOR 부모님 폰
    subject_id BIGINT,
    phone      VARCHAR(20),
    created_at TIMESTAMP   NOT NULL,
    last_seen  TIMESTAMP   NOT NULL,
    expires_at TIMESTAMP   NOT NULL
);
CREATE INDEX ix_app_session_subject ON app_session (kind, subject_id);

CREATE TABLE phone_code (
    phone      VARCHAR(20) PRIMARY KEY,
    code_hash  VARCHAR(64) NOT NULL,
    tries      INT         NOT NULL,
    expires_at TIMESTAMP   NOT NULL
);
