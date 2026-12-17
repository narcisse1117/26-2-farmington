package com.meonjeobom.push;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** 푸시를 받을 기기. 한 사람이 여러 기기를 쓸 수 있고, 한 기기는 한 사람 것 (다른 사람이 로그인하면 옮겨 감) */
@Component
public class Devices {
    private final JdbcTemplate db;

    public Devices(JdbcTemplate db) { this.db = db; }

    /** 앱이 켤 때와 가입할 때 거의 동시에 두 번 부를 수 있다 → 먼저 넣은 쪽이 이기면 고쳐 쓴다 */
    public synchronized void save(String token, String kind, long subject) {
        Timestamp now = Timestamp.from(Instant.now());
        if (db.update("UPDATE device_token SET kind = ?, subject_id = ?, updated_at = ? WHERE token = ?", kind, subject, now, token) > 0) return;
        try {
            db.update("INSERT INTO device_token (token, kind, subject_id, updated_at) VALUES (?,?,?,?)", token, kind, subject, now);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            db.update("UPDATE device_token SET kind = ?, subject_id = ?, updated_at = ? WHERE token = ?", kind, subject, now, token);
        }
    }

    public void remove(String token) { db.update("DELETE FROM device_token WHERE token = ?", token); }

    public void removeAll(String kind, long subject) { db.update("DELETE FROM device_token WHERE kind = ? AND subject_id = ?", kind, subject); }

    /** 등록된 기기 수 (개발자 도구 표시용) */
    public int count(String kind) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM device_token WHERE kind = ?", Integer.class, kind);
        return n == null ? 0 : n;
    }

    public List<String> of(String kind, Collection<Long> subjects) {
        if (subjects.isEmpty()) return List.of();
        String in = String.join(",", subjects.stream().map(x -> "?").toList());
        Object[] args = new Object[subjects.size() + 1];
        args[0] = kind;
        int i = 1;
        for (Long s : subjects) args[i++] = s;
        return db.queryForList("SELECT token FROM device_token WHERE kind = ? AND subject_id IN (" + in + ")", String.class, args);
    }
}
