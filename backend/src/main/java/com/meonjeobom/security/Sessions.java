package com.meonjeobom.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/** 앱 로그인 세션. 토큰은 한 번만 돌려주고, DB에는 해시만 둔다 */
@Component
public class Sessions {
    public enum Kind { PHONE, GUARDIAN, SENIOR }

    /** 요청한 사람. guardianId·seniorId 는 kind 에 맞는 것만 채워진다 */
    public record Identity(Kind kind, Long guardianId, Long seniorId, String phone, String tokenHash) {
        public boolean guardian(long id) { return kind == Kind.GUARDIAN && guardianId != null && guardianId == id; }
        public boolean senior(long id) { return kind == Kind.SENIOR && seniorId != null && seniorId == id; }
    }

    static final Duration PHONE_TTL = Duration.ofHours(1);       // 인증만 하고 가입 전
    static final Duration LONG_TTL = Duration.ofDays(180);       // 자녀·부모님 폰
    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcTemplate db;

    public Sessions(JdbcTemplate db) { this.db = db; }

    public String create(Kind kind, Long subject, String phone) {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        Instant now = Instant.now();
        db.update("INSERT INTO app_session (token_hash, kind, subject_id, phone, created_at, last_seen, expires_at) VALUES (?,?,?,?,?,?,?)",
                hash(token), kind.name(), subject, phone, Timestamp.from(now), Timestamp.from(now),
                Timestamp.from(now.plus(kind == Kind.PHONE ? PHONE_TTL : LONG_TTL)));
        return token;
    }

    public Optional<Identity> find(String token) {
        if (token == null || token.isBlank() || token.length() > 100) return Optional.empty();
        String h = hash(token);
        List<Identity> list = db.query("SELECT kind, subject_id, phone, last_seen FROM app_session WHERE token_hash = ? AND expires_at > ?",
                (rs, i) -> {
                    Kind k = Kind.valueOf(rs.getString("kind"));
                    long sub = rs.getLong("subject_id");
                    Long s = rs.wasNull() ? null : sub;
                    Instant seen = rs.getTimestamp("last_seen").toInstant();
                    if (seen.isBefore(Instant.now().minus(Duration.ofHours(6))))
                        db.update("UPDATE app_session SET last_seen = ? WHERE token_hash = ?", Timestamp.from(Instant.now()), h);
                    return new Identity(k, k == Kind.GUARDIAN ? s : null, k == Kind.SENIOR ? s : null, rs.getString("phone"), h);
                }, h, Timestamp.from(Instant.now()));
        return list.stream().findFirst();
    }

    /** 인증만 한 세션이 가입하면 자녀 세션이 된다 (토큰은 그대로) */
    public void becomeGuardian(String tokenHash, long guardianId) {
        db.update("UPDATE app_session SET kind = ?, subject_id = ?, expires_at = ? WHERE token_hash = ?",
                Kind.GUARDIAN.name(), guardianId, Timestamp.from(Instant.now().plus(LONG_TTL)), tokenHash);
    }

    public void delete(String tokenHash) { db.update("DELETE FROM app_session WHERE token_hash = ?", tokenHash); }

    /** 탈퇴 등: 그 사람의 세션을 모두 끊는다 */
    public void deleteAll(Kind kind, long subject) { db.update("DELETE FROM app_session WHERE kind = ? AND subject_id = ?", kind.name(), subject); }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    public void sweep() {
        db.update("DELETE FROM app_session WHERE expires_at < ?", Timestamp.from(Instant.now()));
        db.update("DELETE FROM phone_code WHERE expires_at < ?", Timestamp.from(Instant.now().minus(Duration.ofHours(1))));
    }

    static String hash(String token) { return OpsLock.sha256("session:" + token); }
}
