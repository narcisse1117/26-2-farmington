package com.meonjeobom.ops;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * H2 파일 DB 를 매일 새벽 zip 으로 백업하고 최근 몇 개만 남긴다 (backend/data/backup/, git 에는 안 올라감).
 * Postgres 나 메모리 DB 면 아무것도 안 한다.
 */
@Slf4j
@Component
public class Backup {
    private final JdbcTemplate db;
    private final boolean h2File;
    private final Path dir;
    private final int keep;

    public Backup(JdbcTemplate db, @Value("${spring.datasource.url:}") String url,
                  @Value("${backup.dir:./data/backup}") String dir, @Value("${backup.keep:7}") int keep) {
        this.db = db;
        this.h2File = url != null && url.startsWith("jdbc:h2:file:");
        this.dir = Path.of(dir);
        this.keep = Math.max(1, keep);
    }

    @Scheduled(cron = "${backup.cron:0 10 4 * * *}")
    public void nightly() {
        if (!h2File) return;
        try {
            Path p = run();
            log.info("DB 백업: {} ({} KB)", p.getFileName(), Files.size(p) / 1024);
        } catch (Exception e) {
            log.error("DB 백업 실패: {}", e.toString());
        }
    }

    /** 지금 백업하고 파일 경로를 돌려준다 */
    public Path run() throws IOException {
        Files.createDirectories(dir);
        Path out = dir.resolve("meonjeobom-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".zip");
        db.execute("BACKUP TO '" + out.toAbsolutePath().toString().replace("'", "''") + "'");
        prune();
        return out;
    }

    void prune() throws IOException {
        List<Path> all;
        try (Stream<Path> s = Files.list(dir)) {
            all = s.filter(p -> p.getFileName().toString().matches("meonjeobom-\\d{8}-\\d{6}\\.zip")).sorted(Comparator.reverseOrder()).toList();
        }
        for (Path old : all.stream().skip(keep).toList()) Files.deleteIfExists(old);
    }
}
