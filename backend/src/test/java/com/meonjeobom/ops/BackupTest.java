package com.meonjeobom.ops;

import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;

/** 파일 DB 를 zip 으로 백업하고, 정한 개수만 남긴다 */
class BackupTest {
    @TempDir Path tmp;

    @Test
    void 백업하고_오래된_것은_지운다() throws Exception {
        String url = "jdbc:h2:file:" + tmp.resolve("db/test").toAbsolutePath() + ";MODE=PostgreSQL";
        DriverManagerDataSource ds = new DriverManagerDataSource(url, "sa", "");
        JdbcTemplate db = new JdbcTemplate(ds);
        db.execute("CREATE TABLE t (v INT)");
        db.update("INSERT INTO t VALUES (42)");
        Path dir = tmp.resolve("backup");
        Files.createDirectories(dir);
        for (String old : new String[]{"20260101-000000", "20260102-000000", "20260103-000000"})
            Files.writeString(dir.resolve("meonjeobom-" + old + ".zip"), "old");
        Files.writeString(dir.resolve("other.txt"), "keep");

        Backup b = new Backup(db, url, dir.toString(), 2);
        Path p = b.run();

        assertThat(p).exists();
        try (ZipFile z = new ZipFile(p.toFile())) { assertThat(z.size()).isGreaterThan(0); }
        try (var s = Files.list(dir)) {
            assertThat(s.map(x -> x.getFileName().toString()).sorted().toList())
                    .containsExactly("meonjeobom-20260103-000000.zip", p.getFileName().toString(), "other.txt");
        }
    }
}
