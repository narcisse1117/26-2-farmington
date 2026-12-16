package com.meonjeobom.incident.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.Model.Coverage;
import com.meonjeobom.incident.Model.Period;
import com.meonjeobom.incident.Model.Policy;
import com.meonjeobom.incident.calc.CoverageTagger;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 보험 앱 '보장내용' 캡처 → Gemini 가 글자를 읽어 보험·담보 목록으로 → 코드가 검사하고 태그·실손 세대를 정한다.
 *
 * - 이름·주민번호·증권번호·주소·전화·계좌는 읽지 말라고 하고, 답에 섞여 와도 코드가 지운다. 캡처 이미지는 저장하지 않는다.
 * - 금액은 캡처에 적힌 숫자를 그대로 옮긴 것 (계산은 비용 에이전트가 코드로 한다).
 * - 실손 세대는 Gemini 가 아니라 가입일로 코드가 정한다.
 */
@Component
public class InsuranceReader {
    private static final Pattern RRN = Pattern.compile("\\d{6}\\s*-\\s*[1-4*]\\d{0,6}");           // 주민번호 모양
    private static final Pattern LONG_NO = Pattern.compile("\\d[\\d-]{9,}");                       // 증권·계좌·전화번호 모양
    private static final Pattern VERSION = Pattern.compile("(\\d{4}\\.\\d{1,2})");
    private static final int MAX_COVERAGES = 150;

    static final String PROMPT = """
            이 이미지들은 한 사람의 보험 앱 '보장내용' 화면 캡처다 (길게 스크롤해 찍었거나 여러 장).
            보험 상품마다 다음을 읽어 JSON 하나로만 답하라. 캡처에 없는 값은 null.
            {"policies":[{
              "insurer": 보험사 이름,
              "product": 상품명 그대로 (괄호 안 판매 버전 포함),
              "kind": 실손의료비 보험이면 "SILSON", 진단비·수술비·일당처럼 정해진 금액을 주는 보험이면 "FIXED",
              "periodFrom": 보험 시작일 "YYYY-MM-DD", "periodTo": 만기일 "YYYY-MM-DD",
              "coverageCount": 화면에 적힌 담보 개수 (예: '담보 79개'), 없으면 읽은 담보 수,
              "coverages":[{"name": 담보 이름 그대로 (괄호 안 조건 포함), "amount": 원 단위 정수 (예: 2만원 → 20000), "unit": 하루당이면 "DAY", 한 번 주면 "ONCE", 비율·후유장해면 "RATE"}]
            }]}
            이름, 주민등록번호, 증권번호, 계약자·피보험자, 주소, 전화번호, 계좌번호는 읽지도 쓰지도 마라.
            보장내용과 관계없는 광고·안내 문구는 무시한다. 같은 담보가 겹쳐 찍혔으면 한 번만 쓴다.
            """;

    private final Explainer llm;
    private final ObjectMapper json = new ObjectMapper();

    public InsuranceReader(Explainer llm) { this.llm = llm; }

    public boolean enabled() { return llm.enabled(); }

    public List<Policy> read(List<Explainer.Image> images) {
        if (!enabled()) throw new CareException("AI 키가 없어 캡처를 읽을 수 없어요. '시연용 보험 넣기'를 써 주세요");
        if (images.isEmpty()) throw new CareException("캡처를 한 장 이상 올려 주세요");
        String answer = llm.askJsonWithImages(PROMPT, images, Duration.ofSeconds(90));
        if (answer == null) throw new CareException("캡처를 읽지 못했어요. 잠시 뒤 다시 올려 주세요");
        List<Policy> out = parse(answer);
        if (out.isEmpty()) throw new CareException("캡처에서 보험을 찾지 못했어요. 보험 앱의 '보장내용' 화면인지 확인해 주세요");
        return out;
    }

    List<Policy> parse(String answer) {
        JsonNode root;
        try { root = json.readTree(answer.strip().replaceAll("^```(json)?|```$", "")); }
        catch (Exception e) { throw new CareException("캡처를 읽지 못했어요. 잠시 뒤 다시 올려 주세요"); }
        List<Policy> out = new ArrayList<>();
        long id = 1;
        for (JsonNode p : root.path("policies")) {
            String product = clean(p.path("product").asText(""));
            if (product.isBlank()) continue;
            String insurer = clean(p.path("insurer").asText(""));
            String kind = "SILSON".equals(p.path("kind").asText()) || product.contains("실손") ? "SILSON" : "FIXED";
            String from = date(p.path("periodFrom").asText(null)), to = date(p.path("periodTo").asText(null));
            var vm = VERSION.matcher(product);
            String version = vm.find() ? vm.group(1) : null;
            List<Coverage> cov = new ArrayList<>();
            for (JsonNode c : p.path("coverages")) {
                if (cov.size() >= MAX_COVERAGES) break;
                String raw = c.path("name").asText("");
                if (RRN.matcher(raw).find() || LONG_NO.matcher(raw).find()) continue; // 개인정보가 섞인 줄은 담보가 아니다
                String name = clean(raw);
                if (name.isBlank()) continue;
                long amount = Math.max(0, c.path("amount").asLong(0));
                String unit = switch (c.path("unit").asText("")) { case "DAY" -> "DAY"; case "RATE" -> "RATE"; default -> "ONCE"; };
                if (cov.stream().anyMatch(x -> x.name().equals(name))) continue;
                cov.add(CoverageTagger.tag(new Coverage(name, amount, unit, List.of())));
            }
            int count = Math.max(cov.size(), p.path("coverageCount").asInt(cov.size()));
            out.add(new Policy(id++, insurer.isBlank() ? null : insurer, product, version, kind,
                    "SILSON".equals(kind) ? silsonGeneration(from) : null, new Period(from, to), active(to), count, List.copyOf(cov),
                    "캡처 " + LocalDate.now()));
        }
        return List.copyOf(out);
    }

    /** 실손 세대는 가입일로 정한다 (4세대 2021.7~, 3세대 2017.4~, 2세대 2009.10~) */
    static Integer silsonGeneration(String from) {
        if (from == null) return null;
        LocalDate d = LocalDate.parse(from);
        if (!d.isBefore(LocalDate.of(2021, 7, 1))) return 4;
        if (!d.isBefore(LocalDate.of(2017, 4, 1))) return 3;
        if (!d.isBefore(LocalDate.of(2009, 10, 1))) return 2;
        return 1;
    }

    private static boolean active(String to) {
        try { return to == null || !LocalDate.parse(to).isBefore(LocalDate.now()); } catch (Exception e) { return true; }
    }

    private static String date(String s) {
        if (s == null || s.equals("null")) return null;
        try { return LocalDate.parse(s.strip().replace('.', '-')).toString(); } catch (Exception e) { return null; }
    }

    /** 개인정보처럼 보이는 숫자는 지운다 */
    static String clean(String s) {
        String t = RRN.matcher(s).replaceAll("").strip();
        t = LONG_NO.matcher(t).replaceAll("").strip();
        return t.length() > 120 ? t.substring(0, 120) : t;
    }
}
