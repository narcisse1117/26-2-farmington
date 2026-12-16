package com.meonjeobom.state;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 메모리에 있던 상태(사고·동의·보험·통화 기록)를 DB 의 app_state 표에 JSON 으로 저장한다.
 * 바뀔 때마다 mark() 로 표시해 두면 2초마다 한 번 모아서 쓰고, 서버가 꺼질 때 남은 것을 쓴다.
 * 서버가 켜질 때 각 서비스가 load() 로 읽어 되살린다. 테스트에서는 꺼 둔다 (app.state.persist=false).
 */
@Component
public class StateStore {
    private static final Logger log = LoggerFactory.getLogger(StateStore.class);

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final boolean enabled;
    private final Map<String, Supplier<Object>> dirty = new ConcurrentHashMap<>();

    public StateStore(JdbcTemplate jdbc, ObjectMapper json, @Value("${app.state.persist:true}") boolean enabled) {
        this.jdbc = jdbc;
        this.json = json;
        this.enabled = enabled;
    }

    public boolean enabled() { return enabled; }

    public ObjectMapper json() { return json; }

    /** 바뀌었다고 표시 (실제 쓰기는 곧 모아서) */
    public void mark(String key, Supplier<Object> snapshot) {
        if (enabled) dirty.put(key, snapshot);
    }

    public Optional<JsonNode> load(String key) {
        if (!enabled) return Optional.empty();
        try {
            List<String> rows = jdbc.queryForList("SELECT body FROM app_state WHERE state_key = ?", String.class, key);
            return rows.isEmpty() ? Optional.empty() : Optional.of(json.readTree(rows.get(0)));
        } catch (Exception e) {
            log.warn("저장해 둔 상태를 읽지 못함 ({}): {} → 처음 상태로 시작", key, e.toString());
            return Optional.empty();
        }
    }

    @Scheduled(fixedDelay = 2_000)
    public void flush() {
        for (String key : List.copyOf(dirty.keySet())) {
            Supplier<Object> s = dirty.remove(key);
            if (s == null) continue;
            try { write(key, json.writeValueAsString(s.get())); }
            catch (Exception e) { log.warn("상태 저장 실패 ({}): {}", key, e.toString()); }
        }
    }

    @PreDestroy
    void close() { flush(); }

    private void write(String key, String body) {
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        int n = jdbc.update("UPDATE app_state SET body = ?, updated_at = ? WHERE state_key = ?", body, now, key);
        if (n == 0) jdbc.update("INSERT INTO app_state (state_key, body, updated_at) VALUES (?, ?, ?)", key, body, now);
    }
}
