-- 푸시 알림을 받을 기기 (FCM 등록 토큰). 로그아웃·탈퇴하면 지운다
CREATE TABLE device_token (
    token      VARCHAR(400) PRIMARY KEY,
    kind       VARCHAR(10)  NOT NULL,   -- GUARDIAN / SENIOR
    subject_id BIGINT       NOT NULL,
    updated_at TIMESTAMP    NOT NULL
);
CREATE INDEX ix_device_subject ON device_token (kind, subject_id);
