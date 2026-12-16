package com.meonjeobom.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** 휴대폰 인증 번호 6자리. 5분 유효, 5번 틀리면 그 번호는 못 쓰고 새로 받아야 한다. DB에는 해시만 */
@Component
public class PhoneCodes {
    public enum Check { OK, WRONG, LOCKED, NONE }

    static final Duration TTL = Duration.ofMinutes(5);
    static final int MAX_TRIES = 5;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcTemplate db;

    public PhoneCodes(JdbcTemplate db) { this.db = db; }

    public String issue(String phone) {
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        Timestamp exp = Timestamp.from(Instant.now().plus(TTL));
        if (db.update("UPDATE phone_code SET code_hash = ?, tries = 0, expires_at = ? WHERE phone = ?", hash(phone, code), exp, phone) == 0)
            db.update("INSERT INTO phone_code (phone, code_hash, tries, expires_at) VALUES (?,?,0,?)", phone, hash(phone, code), exp);
        return code;
    }

    public synchronized Check check(String phone, String code) {
        List<Object[]> rows = db.query("SELECT code_hash, tries, expires_at FROM phone_code WHERE phone = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getInt(2), rs.getTimestamp(3).toInstant()}, phone);
        if (rows.isEmpty() || ((Instant) rows.get(0)[2]).isBefore(Instant.now())) return Check.NONE;
        if ((int) rows.get(0)[1] >= MAX_TRIES) return Check.LOCKED;
        if (code != null && OpsLock.same(hash(phone, code.strip()), (String) rows.get(0)[0])) {
            db.update("DELETE FROM phone_code WHERE phone = ?", phone);
            return Check.OK;
        }
        db.update("UPDATE phone_code SET tries = tries + 1 WHERE phone = ?", phone);
        return Check.WRONG;
    }

    static String hash(String phone, String code) { return OpsLock.sha256("code:" + phone + ":" + code); }
}
