package com.meonjeobom.incident.calc;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 안부전화·봄이 대화에서 들은 부모님 말 → 위험 신호와 필요한 사고 대응(계획서 5대 사고). 판정은 이 코드 규칙만 한다.
 * 급성통증(뇌졸중·뇌출혈·심장) · 외상골절(넘어져 못 일어남) · 안전실종(길 잃음) · 인지장애(날짜·기억 혼동) · 심리고립(외로움·의욕 저하·위기)
 * AI(Gemini)는 사투리·돌려 말한 증상을 '근거 문장과 함께' 보탤 수만 있고, 그 근거가 실제 말에 없으면 버린다.
 * 진단이 아니라 "지금 병원으로 가야 하는지"를 가족에게 빨리 알리는 경고다.
 */
public final class RedFlagRules {
    public enum Level { NONE, WATCH, URGENT, EMERGENCY }

    /** code: 증상 코드, label: 화면 이름, quote: 부모님 말에서 걸린 부분 */
    public record Sign(String code, String label, String quote) {}

    /** type: 열어야 할 사고 종류 (IncidentType 이름, 신호가 없으면 null) */
    public record Result(Level level, String pattern, String title, List<Sign> signs, String action, String note,
                         Set<String> aiSigns, String source, String type) {
        public boolean emergency() { return level == Level.EMERGENCY; }

        /** 사고 대응을 바로 연다: 응급은 모두, 인지장애·심리고립은 '오늘 챙길 일'이라 진료 권함 단계에서 연다 */
        public boolean opens() {
            return level == Level.EMERGENCY || level == Level.URGENT && ("COGNITIVE".equals(type) || "ISOLATION".equals(type));
        }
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
            w("BREATH", "숨참", "숨이.{0,3}?(차|막|가빠)|숨쉬기.{0,3}?힘들"),
            // 계획서 표 8 ② 예방: 통증 전조(수면 장애 등). 혼자서는 '살펴봄', 날짜별로 모아 추세를 본다 (PrecursorTrend)
            w("SLEEP", "수면 문제", "잠을? ?(잘 |통 |전혀 )?못 ?자|잠이 ?(잘 |통 )?안 ?(와|오)|한숨도 못 잤|자다가.{0,4}?(자꾸|여러 번|계속) ?깨|불면"),
            // 외상골절
            w("FALL", "넘어짐", "넘어(졌|져|짐)|자빠(졌|져)|미끄러(졌|져)|쓰러(졌|져)|낙상"),
            w("CANT_GET_UP", "못 일어남", "(못|안) ?일어나|일어날 수가 없|일어나지를? ?못|꼼짝을? ?못|못 움직|움직일 수가 없"),
            w("BONE", "뼈·관절 다침", "(허리|고관절|엉덩이|골반|다리|팔|손목|발목|무릎).{0,6}?(부러|금이|퉁퉁|부었|못 쓰|뚝)|뼈가.{0,4}?(부러|나간)"),
            // 안전실종
            w("LOST", "길 잃음", "(여기|어디).{0,4}?(어딘지|어디인지).{0,4}?모르|길을 ?잃|집을 못 찾|집에 ?가는 길|돌아가는 길을? ?모르|어떻게 가는지 모르"),
            // 인지장애
            // 계획서 표 8 ① 예방: 초조·환각 (섬망·치매 행동심리증상)
            w("HALLUC", "환각·의심", "(누가|모르는 사람이|도둑이).{0,6}?(들어왔|들어와|숨어|훔쳐)|벌레가.{0,6}?(보여|기어)|(돈|지갑|통장|반지|패물).{0,8}?(훔쳐|가져갔|누가 가져)|헛것|귀신이|(죽은|돌아가신).{0,12}?(왔|봤|만났|찾아)|누가.{0,4}?(나를|날).{0,6}?(죽이|해치|감시|엿보)"),
            w("AGITATED", "초조·흥분", "안절부절|가만히.{0,3}?못 있|(밤에|밤새).{0,6}?(돌아다니|서성)|자꾸.{0,4}?화가 ?나|(소리를|고함을).{0,3}?(질렀|지르)|(때렸|밀쳤|집어던졌)"),
            w("CONFUSED", "날짜·기억 혼동", "(오늘이|지금이).{0,6}?(며칠|무슨 요일|몇 월|언제)인지.{0,3}?모르|누군지.{0,3}?모르|기억이.{0,3}?(안|잘 안) ?나|깜빡깜빡|자꾸 (잊|까먹)|방금.{0,10}?(잊|까먹)"),
            // 심리고립
            w("LONELY", "외로움", "외로|쓸쓸|아무도.{0,4}?(안 와|안 찾|연락이? ?없|없어)|말할 사람이? ?없|사람 구경"),
            w("LOW_MOOD", "의욕 저하", "의욕이? ?없|아무것도 하기 싫|(밥|식사).{0,3}?(먹기|하기).{0,3}?싫|입맛이? ?(없|뚝)|기운이 ?하나도 ?없"),
            w("HOPELESS", "위기 신호", "죽고 ?싶|살기 싫|그만 살|사는 게.{0,4}?(의미|재미)가? ?없|없어지고 싶"));

    static final Map<String, String> LABELS = new LinkedHashMap<>();
    static { WORDS.forEach(x -> LABELS.put(x.code, x.label)); }

    private static final String SRC_BLEED = "위험 신호 규칙 · 지주막하 출혈 증상 (서울대학교병원 의학정보·MSD 매뉴얼)";
    private static final String SRC_STROKE = "위험 신호 규칙 · 뇌졸중 경고 증상 (말 어눌·한쪽 마비·얼굴 처짐)";
    private static final String SRC_HEART = "위험 신호 규칙 · 심장 응급 경고 증상";
    private static final String SRC_FALL = "위험 신호 규칙 · 낙상 뒤 못 일어남 (고관절 골절 의심 · 억지로 일으키지 않기)";
    private static final String SRC_LOST = "위험 신호 규칙 · 길 잃음 (치매 노인 실종 초기 대응)";
    private static final String SRC_MEMORY = "위험 신호 규칙 · 날짜·기억 혼동 (치매안심센터 선별검사 권고)";
    private static final String SRC_AGITATION = "위험 신호 규칙 · 초조·환각 (갑자기 생기면 섬망 의심 · 치매 행동심리증상)";
    private static final String SRC_MOOD = "위험 신호 규칙 · 외로움·의욕 저하 (노인 우울·고립 선별)";
    private static final String SRC_CRISIS = "위험 신호 규칙 · 위기 신호 (자살예방상담전화 109)";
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
            return result(Level.EMERGENCY, "STROKE", "뇌졸중이 의심되는 신호", signs, fromAi, SRC_STROKE, "ACUTE");
        // 2) 뇌졸중·뇌출혈 의심 (지주막하 출혈 증상: 두통·어지럼 / 구토 / 목 경직): 머리(두통·어지럼) · 속(구토·메스꺼움) · 뒷목, 세 묶음
        int groups = (c.contains("HEADACHE") || c.contains("DIZZY") ? 1 : 0) + (c.contains("VOMIT") || c.contains("NAUSEA") ? 1 : 0) + (c.contains("NECK") ? 1 : 0);
        if (groups == 3) return result(Level.EMERGENCY, "BRAIN_BLEED", "뇌졸중·뇌출혈 의심 신호", signs, fromAi, SRC_BLEED, "ACUTE");
        // 3) 심장: 가슴 통증 + 식은땀이나 숨참
        if (c.contains("CHEST") && (c.contains("SWEAT") || c.contains("BREATH")))
            return result(Level.EMERGENCY, "HEART", "심장 응급일 수 있는 신호", signs, fromAi, SRC_HEART, "ACUTE");
        // 4) 외상골절: 넘어졌고 못 일어나거나 뼈·관절을 다침
        if (c.contains("FALL") && (c.contains("CANT_GET_UP") || c.contains("BONE")) || c.contains("BONE") && c.contains("CANT_GET_UP"))
            return result(Level.EMERGENCY, "FALL", "낙상·골절 의심 신호", signs, fromAi, SRC_FALL, "FRACTURE");
        // 5) 안전실종: 지금 길을 잃으심
        if (c.contains("LOST")) return result(Level.EMERGENCY, "LOST", "길을 잃으셨을 수 있는 신호", signs, fromAi, SRC_LOST, "MISSING");
        if (groups == 2) return result(Level.URGENT, "BRAIN_BLEED", "뇌졸중·뇌출혈 의심 신호", signs, fromAi, SRC_BLEED, "ACUTE");
        if (c.contains("CHEST")) return result(Level.URGENT, "HEART", "가슴 통증 신호", signs, fromAi, SRC_HEART, "ACUTE");
        // 6) 심리고립: 위기 신호는 하나만 있어도, 외로움 + 의욕 저하는 함께
        if (c.contains("HOPELESS")) return result(Level.URGENT, "CRISIS", "마음이 많이 힘드신 신호", signs, fromAi, SRC_CRISIS, "ISOLATION");
        if (c.contains("LONELY") && c.contains("LOW_MOOD")) return result(Level.URGENT, "LONELY", "외로움·의욕 저하 신호", signs, fromAi, SRC_MOOD, "ISOLATION");
        // 7) 인지장애: 환각·의심은 하나만 있어도, 초조·흥분은 기억 혼동과 함께일 때
        if (c.contains("HALLUC") || c.contains("AGITATED") && c.contains("CONFUSED"))
            return result(Level.URGENT, "AGITATION", "초조·환각 신호", signs, fromAi, SRC_AGITATION, "COGNITIVE");
        // 날짜·기억 혼동
        if (c.contains("CONFUSED")) return result(Level.URGENT, "MEMORY", "기억·판단 변화 신호", signs, fromAi, SRC_MEMORY, "COGNITIVE");
        if (c.contains("FALL") || c.contains("CANT_GET_UP") || c.contains("BONE"))
            return result(Level.URGENT, "FALL", "넘어짐 신호", signs, fromAi, SRC_FALL, "FRACTURE");
        if (!signs.isEmpty()) return result(Level.WATCH, "WATCH", "살펴볼 신호", signs, fromAi, "위험 신호 규칙", null);
        return new Result(Level.NONE, "NONE", null, List.of(), null, null, Set.of(), null, null);
    }

    private static Result result(Level level, String pattern, String title, List<Sign> signs, Set<String> ai, String src, String type) {
        String action = switch (pattern) {
            case "FALL" -> level == Level.EMERGENCY ? "지금 바로 119 · 억지로 일으키지 않기 · 가족에게 함께 알림" : "오늘 안에 진료 · 아픈 곳이 붓거나 못 걸으시면 119";
            case "LOST" -> "통화를 끊지 말고 주변에 보이는 간판·건물 여쭤보기 · 가족이 위치 확인 · 못 찾으면 바로 112";
            case "MEMORY" -> "가족이 오늘 연락드리기 · 치매안심센터 검진 예약 · 갑자기 심해졌거나 열이 나면 119";
            case "AGITATION" -> "말로 맞서지 말고 안심시켜 드리기 · 며칠 사이 갑자기 생겼거나 열·처짐이 있으면 섬망일 수 있어 오늘 진료나 119 · 막막하면 1899-9988";
            case "LONELY" -> "가족이 오늘 전화·방문 · 노인맞춤돌봄 신청으로 정기 안부 늘리기";
            case "CRISIS" -> "가족이 오늘 꼭 연락·방문 · 혼자 두지 않기 · 자살예방상담전화 109 (24시간)";
            default -> switch (level) {
                case EMERGENCY -> "지금 바로 119 · 혼자 운전해서 가지 않기 · 가족에게 함께 알림";
                case URGENT -> "오늘 안에 진료 · 갑자기 심해지면 바로 119";
                default -> "가족이 한 번 더 여쭤보기";
            };
        };
        return new Result(level, pattern, title, List.copyOf(signs), action, NOTE, Set.copyOf(ai), src, type);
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
