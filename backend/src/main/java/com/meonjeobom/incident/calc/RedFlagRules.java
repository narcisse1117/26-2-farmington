package com.meonjeobom.incident.calc;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 안부전화에서 들은 부모님 말 → 위험 신호. 판정은 이 코드 규칙만 한다.
 * AI(Gemini)는 사투리·돌려 말한 증상을 '근거 문장과 함께' 보탤 수만 있고, 그 근거가 실제 말에 없으면 버린다.
 * 진단이 아니라 "지금 병원으로 가야 하는지"를 가족에게 빨리 알리는 경고다.
 */
public final class RedFlagRules {
    public enum Level { NONE, WATCH, URGENT, EMERGENCY }

    /** code: 증상 코드, label: 화면 이름, quote: 부모님 말에서 걸린 부분 */
    public record Sign(String code, String label, String quote) {}

    public record Result(Level level, String pattern, String title, List<Sign> signs, String action, String note,
                         Set<String> aiSigns, String source) {
        public boolean emergency() { return level == Level.EMERGENCY; }
    }

    private record Word(String code, String label, Pattern p) {}

    private static Word w(String code, String label, String regex) { return new Word(code, label, Pattern.compile(regex)); }

    /** 증상 낱말 (부모님이 실제로 쓰는 말 위주) */
    static final List<Word> WORDS = List.of(
            w("HEADACHE", "두통", "머리가.{0,4}?(아프|아파|깨질|지끈|띵)|두통"),
            w("DIZZY", "어지러움", "어지럽|어지러|핑 ?돌|빙빙 ?돌"),
            w("VOMIT", "구토", "토했|토하|토할|구토"),
            w("NAUSEA", "메스꺼움", "울렁|메스껍|메스꺼|메슥|구역질"),
            w("NECK", "뒷목 뻐근함", "(뒷목|목덜미).{0,6}?(뻐근|뻣뻣|땡|당기|당겨|아프|아파)|목이.{0,3}?뻣뻣"),
            w("SLURRED", "말 어눌함", "말이.{0,4}?어눌|어눌|발음이.{0,3}?(꼬|새)|말이 잘 안 나와"),
            w("WEAK_SIDE", "한쪽 힘 빠짐", "(왼|오른|한)쪽 ?(팔|다리|손|발).{0,6}?(힘이 없|힘이 빠|저리|안 움직|마비)"),
            w("FACE", "얼굴 처짐", "입이.{0,8}?돌아|얼굴.{0,6}?(비뚤|처져|돌아)"),
            w("CHEST", "가슴 통증", "가슴이?.{0,6}?(아프|아파|답답|조이|쥐어짜|찢어)|흉통"),
            w("SWEAT", "식은땀", "식은땀"),
            w("BREATH", "숨참", "숨이.{0,3}?(차|막|가빠)|숨쉬기.{0,3}?힘들"));

    static final Map<String, String> LABELS = new LinkedHashMap<>();
    static { WORDS.forEach(x -> LABELS.put(x.code, x.label)); }

    private static final String SRC_BLEED = "위험 신호 규칙 · 지주막하 출혈 증상 (서울대학교병원 의학정보·MSD 매뉴얼)";
    private static final String SRC_STROKE = "위험 신호 규칙 · 뇌졸중 경고 증상 (말 어눌·한쪽 마비·얼굴 처짐)";
    private static final String SRC_HEART = "위험 신호 규칙 · 심장 응급 경고 증상";
    public static final String NOTE = "진단이 아니라 경고예요";

    private RedFlagRules() {}

    /** 증상 코드 → 화면 이름 (AI에게 줄 목록) */
    public static Map<String, String> labels() { return Collections.unmodifiableMap(LABELS); }

    public static Result judge(String said) { return judge(said, List.of()); }

    /** aiSigns: AI가 근거(quote)와 함께 보탠 증상. 목록에 없는 코드, 말에 없는 근거는 버린다 */
    public static Result judge(String said, List<Sign> aiSigns) {
        String text = said == null ? "" : said;
        Map<String, Sign> found = new LinkedHashMap<>();
        Map<String, Integer> pos = new HashMap<>();
        for (Word x : WORDS) {
            Matcher m = x.p.matcher(text);
            while (m.find()) {
                if (negated(text, m.start(), m.end())) continue;
                pos.put(x.code, m.start());
                found.put(x.code, new Sign(x.code, x.label, m.group()));
                break;
            }
        }
        Set<String> fromAi = new LinkedHashSet<>();
        String flat = text.replaceAll("\\s+", "");
        if (aiSigns != null) for (Sign s : aiSigns) {
            if (s == null || !LABELS.containsKey(s.code()) || found.containsKey(s.code())) continue;
            String q = s.quote() == null ? "" : s.quote().replaceAll("\\s+", "");
            if (q.isEmpty() || !flat.contains(q)) continue;
            found.put(s.code(), new Sign(s.code(), LABELS.get(s.code()), s.quote().trim()));
            pos.put(s.code(), text.indexOf(s.quote().trim()) < 0 ? Integer.MAX_VALUE : text.indexOf(s.quote().trim()));
            fromAi.add(s.code());
        }
        List<Sign> signs = new ArrayList<>(found.values());
        signs.sort(Comparator.comparingInt(s -> pos.getOrDefault(s.code(), Integer.MAX_VALUE)));
        Set<String> c = found.keySet();

        // 1) 뇌졸중: 하나만 있어도 응급 (FAST)
        if (c.contains("SLURRED") || c.contains("WEAK_SIDE") || c.contains("FACE"))
            return result(Level.EMERGENCY, "STROKE", "뇌졸중이 의심되는 신호", signs, fromAi, SRC_STROKE);
        // 2) 뇌졸중·뇌출혈 의심 (지주막하 출혈 증상: 두통·어지럼 / 구토 / 목 경직): 머리(두통·어지럼) · 속(구토·메스꺼움) · 뒷목, 세 묶음
        int groups = (c.contains("HEADACHE") || c.contains("DIZZY") ? 1 : 0) + (c.contains("VOMIT") || c.contains("NAUSEA") ? 1 : 0) + (c.contains("NECK") ? 1 : 0);
        if (groups == 3) return result(Level.EMERGENCY, "BRAIN_BLEED", "뇌졸중·뇌출혈 의심 신호", signs, fromAi, SRC_BLEED);
        // 3) 심장: 가슴 통증 + 식은땀이나 숨참
        if (c.contains("CHEST") && (c.contains("SWEAT") || c.contains("BREATH")))
            return result(Level.EMERGENCY, "HEART", "심장 응급일 수 있는 신호", signs, fromAi, SRC_HEART);
        if (groups == 2) return result(Level.URGENT, "BRAIN_BLEED", "뇌졸중·뇌출혈 의심 신호", signs, fromAi, SRC_BLEED);
        if (c.contains("CHEST")) return result(Level.URGENT, "HEART", "가슴 통증 신호", signs, fromAi, SRC_HEART);
        if (!signs.isEmpty()) return result(Level.WATCH, "WATCH", "살펴볼 신호", signs, fromAi, "위험 신호 규칙");
        return new Result(Level.NONE, "NONE", null, List.of(), null, null, Set.of(), null);
    }

    private static Result result(Level level, String pattern, String title, List<Sign> signs, Set<String> ai, String src) {
        String action = switch (level) {
            case EMERGENCY -> "지금 바로 119 · 혼자 운전해서 가지 않기 · 가족에게 함께 알림";
            case URGENT -> "오늘 안에 진료 · 갑자기 심해지면 바로 119";
            default -> "가족이 한 번 더 여쭤보기";
        };
        return new Result(level, pattern, title, List.copyOf(signs), action, NOTE, Set.copyOf(ai), src);
    }

    /** "어지럽진 않아", "안 토했어", "토하지도 않았고" 처럼 아니라고 한 말 */
    static boolean negated(String t, int start, int end) {
        String before = t.substring(Math.max(0, start - 2), start);
        if (before.matches(".*안\\s?$") || before.endsWith("안")) return true;
        int stop = end;
        while (stop < t.length() && stop - end < 6 && ".,!?\n".indexOf(t.charAt(stop)) < 0) stop++;
        String after = t.substring(end, stop);
        return after.contains("않") || after.contains("없") || after.contains("아니");
    }
}
