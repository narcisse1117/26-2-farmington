package com.meonjeobom.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 관제 지도에 띄우는 실시간 값. 5분 동안 같은 값을 돌려준다 (공공 API 호출 횟수 아끼기).
 * - 응급실 실시간 가용병상 (국립중앙의료원, 서울 전체): .env 의 DATA_GO_KR_KEY
 * - 실종경보 건수 (경찰청 안전Dream): .env 의 SAFE182_ESNTL_ID, SAFE182_AUTH_KEY
 *   실종자 이름·사진·장소는 받더라도 밖으로 내보내지 않는다. 건수만.
 */
@Component
public class MapLive {

    private static final Duration TTL = Duration.ofMinutes(5);
    /** 안전Dream 대상 구분: 070 = 치매질환자 */
    private static final String DEMENTIA = "070";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json;
    private final String dataKey;
    private final String safeId;
    private final String safeKey;

    private volatile Live cached;

    public MapLive(ObjectMapper json,
                   @Value("${public-data.key:}") String dataKey,
                   @Value("${safe182.esntl-id:}") String safeId,
                   @Value("${safe182.auth-key:}") String safeKey) {
        this.json = json;
        this.dataKey = dataKey;
        this.safeId = safeId;
        this.safeKey = safeKey;
    }

    /** hpid → 병상 */
    public record Beds(String name, Integer er, Integer ward, Integer surgery, String updated) {}

    /** 전국 실종경보 수, 그중 치매질환자, 그중 발생 장소가 서울인 건 */
    public record Missing(int total, int dementia, int dementiaSeoul, int checked) {}

    public record Live(Map<String, Beds> er, Missing missing, List<String> errors, Instant at) {}

    public synchronized Live now() {
        Live c = cached;
        if (c != null && c.at().plus(TTL).isAfter(Instant.now())) return c;
        List<String> errors = new ArrayList<>();
        Map<String, Beds> er = Map.of();
        Missing missing = null;
        try { er = erBeds(); } catch (RuntimeException e) { errors.add("응급실: " + e.getMessage()); }
        try { missing = missingCount(); } catch (RuntimeException e) { errors.add("실종경보: " + e.getMessage()); }
        // 둘 다 실패하면 이전 값을 그대로 쓰고 1분 뒤 다시 시도
        if (er.isEmpty() && missing == null && c != null) {
            cached = new Live(c.er(), c.missing(), errors, Instant.now().minus(TTL).plusSeconds(60));
            return cached;
        }
        cached = new Live(er, missing, errors, Instant.now());
        return cached;
    }

    // ---------- 응급실 ----------
    Map<String, Beds> erBeds() {
        if (dataKey.isBlank()) throw new IllegalStateException("DATA_GO_KR_KEY 없음");
        String url = "https://apis.data.go.kr/B552657/ErmctInfoInqireService/getEmrrmRltmUsefulSckbdInfoInqire"
                + "?serviceKey=" + enc(dataKey) + "&STAGE1=" + enc("서울특별시") + "&pageNo=1&numOfRows=300";
        byte[] body = send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).GET().build());
        Map<String, Beds> out = new LinkedHashMap<>();
        try {
            var f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var doc = f.newDocumentBuilder().parse(new ByteArrayInputStream(body));
            NodeList items = doc.getElementsByTagName("item");
            for (int i = 0; i < items.getLength(); i++) {
                Element it = (Element) items.item(i);
                String id = text(it, "hpid");
                if (id == null) continue;
                out.put(id, new Beds(text(it, "dutyName"), num(it, "hvec"), num(it, "hvgc"), num(it, "hvoc"), text(it, "hvidate")));
            }
        } catch (Exception e) {
            throw new IllegalStateException("응답을 읽지 못함", e);
        }
        if (out.isEmpty()) throw new IllegalStateException("응답에 병원이 없음");
        return out;
    }

    // ---------- 실종경보 ----------
    Missing missingCount() {
        if (safeId.isBlank() || safeKey.isBlank()) throw new IllegalStateException("SAFE182 키 없음");
        int total = 0, dementia = 0, seoul = 0, checked = 0;
        for (int page = 1; page <= 10; page++) {
            String form = "esntlId=" + enc(safeId) + "&authKey=" + enc(safeKey) + "&rowSize=100&page=" + page;
            byte[] body = send(HttpRequest.newBuilder(URI.create("https://www.safe182.go.kr/api/lcm/amberList.do"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build());
            JsonNode root;
            try { root = json.readTree(body); } catch (java.io.IOException e) { throw new IllegalStateException("JSON 아님"); }
            if (!"00".equals(root.path("result").asText())) throw new IllegalStateException(root.path("msg").asText("실패"));
            total = root.path("totalCount").asInt(total);
            JsonNode list = root.path("list");
            for (JsonNode x : list) {
                checked++;
                if (!DEMENTIA.equals(x.path("writngTrgetDscd").asText())) continue;
                dementia++;
                if (x.path("occrAdres").asText("").startsWith("서울")) seoul++;
            }
            if (list.size() < 100 || checked >= total) break;
        }
        return new Missing(total, dementia, seoul, checked);
    }

    private byte[] send(HttpRequest req) {
        try {
            HttpResponse<byte[]> res = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() >= 400) throw new IllegalStateException("HTTP " + res.statusCode());
            return res.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("요청 중단");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("연결 실패");
        }
    }

    private static String text(Element e, String tag) {
        NodeList n = e.getElementsByTagName(tag);
        if (n.getLength() == 0) return null;
        String s = n.item(0).getTextContent();
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static Integer num(Element e, String tag) {
        String s = text(e, tag);
        if (s == null) return null;
        try { return Integer.parseInt(s); } catch (NumberFormatException x) { return null; }
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
}
