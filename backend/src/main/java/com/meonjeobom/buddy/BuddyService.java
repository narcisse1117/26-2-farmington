package com.meonjeobom.buddy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.AccidentRule;
import com.meonjeobom.care.CareService;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.agent.CallSummarizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 말벗 봄이 (부모님 앱 P07). 부모님이 먼저 말을 걸고, 봄이는 AI 안부전화와 같은 '최근 이야기'({@link ParentMemory})를 보고 이어서 말한다.
 *
 * 단계:
 * 1. 긴급 (넘어졌어·숨이 차 등): AI 판단 없이 규칙({@link AccidentRule})으로 '도와주세요'와 같은 흐름을 연다 → 자녀 알림 + 사고 건
 * 2. 확인 (통증·잠·약·일정 등): 봄이가 되묻고 "따님께 전해 드릴까요?" → 부모님이 '응, 전해 줘'를 누른 말만 자녀에게 간다
 * 3. 추세 (초조·혼란·고립): 한 번으로는 알리지 않는다. 7일에 3번 이상이면 '관찰'로 자녀에게 (안부전화 요약 동의가 있을 때만)
 * 4. 일상: 대화만 하고 넘기지 않는다
 *
 * 진단하지 않는다: 자녀에게는 "환각 증세"가 아니라 하신 말과 횟수만 보낸다.
 * Gemini(REST, CallSummarizer 와 같은 키) 가 없거나 실패하면 키워드 규칙과 정해진 문장으로 답한다 (시연이 API 상태에 흔들리지 않게).
 */
@Service
public class BuddyService {

    public record Msg(String who, String text, String at) {}          // who: BUDDY · PARENT
    public record Relay(long id, String at, String kind, String text) {} // kind: 전할 말 · 관찰 · 긴급
    /** 앱이 그리는 대화창 */
    public record BuddyView(List<Msg> messages, List<String> quick, String pendingRelay, boolean emergency) {}

    private static final java.util.Set<String> MOOD_BUTTONS = java.util.Set.of(
            "잘 잤어요", "그저 그래요", "잘 못 잤어요", "잘 먹었어요", "입맛이 없어요", "좋아요", "마음이 힘들어요");
    static final List<String> TREND = List.of("CONFUSION", "AGITATION", "ISOLATION");
    private static final Map<String, String> TREND_LABEL = Map.of(
            "CONFUSION", "헷갈리거나 없는 일을 말씀하심", "AGITATION", "초조하고 불안해하심", "ISOLATION", "외롭다·아무도 없다고 하심");
    private static final int TREND_COUNT = 3;
    private static final int KEEP = 40;
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final ParentMemory memory;
    private final CareService care;
    private final IncidentService incidents;
    private final Profiles profiles;
    private final CallSummarizer llm;
    private final boolean llmOn;
    /** 대화용 모델. 기본 flash-lite (gemini-3.5-flash 는 답이 10~30초 걸릴 때가 있어 대화에 안 맞음) */
    private final String model;
    private final ObjectMapper json;

    private final Map<Long, Deque<Msg>> chats = new ConcurrentHashMap<>();
    private final Map<Long, Deque<Relay>> relays = new ConcurrentHashMap<>();
    /** 부모님이 '응, 전해 줘'를 누르면 보낼 말 */
    private final Map<Long, String> pending = new ConcurrentHashMap<>();

    /** 부모님 등록 해제: 말벗 대화·전달 기록을 지운다 */
    public void forget(long seniorId) {
        chats.remove(seniorId);
        relays.remove(seniorId);
        pending.remove(seniorId);
        trendSent.keySet().removeIf(k -> k.startsWith(seniorId + ":"));
    }
    /** 같은 추세 관찰을 일주일에 한 번만 보낸다: seniorId:kind → 보낸 시각 */
    private final Map<String, LocalDateTime> trendSent = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private com.meonjeobom.incident.CallWatchAgent watch; // 위험 신호 판정 (없으면 낱말 사고 규칙만)

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWatch(com.meonjeobom.incident.CallWatchAgent watch) { this.watch = watch; }

    /** 실종 뒤 마음 체크 (찾은 뒤 2주, 하루 한 번 평소 안부 질문) */
    private com.meonjeobom.incident.MoodCheck mood;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setMood(com.meonjeobom.incident.MoodCheck mood) { this.mood = mood; }

    /** 심리고립 노인맞춤돌봄: 생활지원사 첫 방문 날짜를 어머님께 미리 알린다 */
    private com.meonjeobom.incident.CustomCare customCare;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCustomCare(com.meonjeobom.incident.CustomCare customCare) { this.customCare = customCare; }

    /** 심리고립 복지관 맞춤 연결: 봄이가 좋아하시는 걸 여쭤보고 가까운 곳을 권한다 */
    private com.meonjeobom.incident.SocialMatch social;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSocial(com.meonjeobom.incident.SocialMatch social) { this.social = social; }

    private com.meonjeobom.incident.LifeSignals signals;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSignals(com.meonjeobom.incident.LifeSignals signals) { this.signals = signals; }

    public BuddyService(ParentMemory memory, CareService care, IncidentService incidents, Profiles profiles, CallSummarizer llm, ObjectMapper json,
                        @Value("${demo.mode:false}") boolean demoMode,
                        @Value("${gemini.buddy-model:gemini-3.5-flash-lite}") String model) {
        this.memory = memory;
        this.care = care;
        this.incidents = incidents;
        this.profiles = profiles;
        this.llm = llm;
        this.llmOn = llm.ready() && !demoMode; // 키가 없거나 시연 재생 모드면 정해진 문장으로
        this.json = json;
        this.model = model;
    }

    /** 대화창 열기. 처음이면 봄이가 최근 이야기로 먼저 말을 건다 */
    public BuddyView open(long seniorId) {
        Deque<Msg> chat = chat(seniorId);
        String notice = customCare == null ? null : customCare.parentNotice(seniorId);
        if (notice != null) {
            if (chat.isEmpty()) push(seniorId, "BUDDY", "안녕하세요, 봄이예요.");
            push(seniorId, "BUDDY", notice);
        }
        String found = social == null ? null : social.parentNotice(seniorId);
        if (found != null) {
            if (chat.isEmpty()) push(seniorId, "BUDDY", "안녕하세요, 봄이예요.");
            push(seniorId, "BUDDY", found);
        }
        var sq = social == null ? null : social.ask(seniorId);
        if (sq != null) {
            if (chat.isEmpty()) push(seniorId, "BUDDY", "안녕하세요, 봄이예요.");
            if (sq.text() != null) push(seniorId, "BUDDY", sq.text());
            return view(seniorId, sq.quick(), false);
        }
        var q = mood == null ? null : mood.today(seniorId);
        if (q != null) {
            if (chat.isEmpty()) push(seniorId, "BUDDY", "안녕하세요, 봄이예요.");
            push(seniorId, "BUDDY", q.text());
            return view(seniorId, q.quick(), false);
        }
        if (chat.isEmpty()) {
            List<String> f = memory.followUps(seniorId);
            String hello = f.isEmpty()
                    ? "안녕하세요, 봄이예요. 오늘 하루는 어떠셨어요?"
                    : "아까 " + f.get(0) + " 이야기를 하셨죠. 지금은 좀 어떠세요?";
            push(seniorId, "BUDDY", hello);
        }
        return view(seniorId, List.of(), false);
    }

    /** 부모님 말 한마디 → 봄이 답 */
    public synchronized BuddyView say(long seniorId, String text) {
        if (text == null || text.isBlank()) return view(seniorId, List.of(), false);
        String said = text.strip();
        if (signals != null) signals.saw(seniorId, "말벗 봄이 대화");
        push(seniorId, "PARENT", said);
        pending.remove(seniorId);

        // 복지관 연결 질문의 버튼을 누르셨으면 바로 받는다
        if (social != null && social.isButton(said) && social.waiting(seniorId)) {
            var r = social.answer(seniorId, said);
            push(seniorId, "BUDDY", r.text());
            return view(seniorId, r.quick(), false);
        }

        // 마음 체크 버튼을 누르셨으면 바로 받는다 (평소 안부 질문의 답)
        if (mood != null && mood.waiting(seniorId) && MOOD_BUTTONS.contains(said)) {
            push(seniorId, "BUDDY", mood.answer(seniorId, said));
            return view(seniorId, List.of(), false);
        }

        // 1. 긴급: 규칙이 먼저 (AI 판단을 기다리지 않음)
        var hit = AccidentRule.match(said);
        if (hit.isPresent()) {
            care.note(seniorId, "말벗 봄이", "대화 중 '" + hit.get() + "' → 자녀 알림·119 요청");
            care.parentSos(seniorId);
            incidents.openFromSos(seniorId);
            addRelay(seniorId, "긴급", "봄이와 대화 중 \"" + said + "\"라고 하셨어요.");
            push(seniorId, "BUDDY", "많이 놀라셨죠. 자녀분들께 바로 알렸어요. 움직이지 마시고, 많이 아프시면 아래 119 버튼을 누르세요.");
            return view(seniorId, List.of(), true);
        }

        // 2. 뇌졸중·심장 위험 신호: 안부전화 에이전트와 같은 판정 (계획서: 전화와 챗봇은 같은 대화 분석 엔진)
        if (watch != null) {
            var heard = watch.hearChat(seniorId, said);
            if (heard.incidentId() != null) {
                boolean urgent = heard.level() == com.meonjeobom.incident.calc.RedFlagRules.Level.EMERGENCY;
                addRelay(seniorId, urgent ? "긴급" : "관찰", "봄이와 대화 중 \"" + said + "\"라고 하셨어요.");
                String reply = switch (heard.type() == null ? "" : heard.type()) {
                    case "MISSING" -> "괜찮아요, 자녀분들께 바로 알렸어요. 그 자리에 계시고, 주변에 보이는 간판이나 건물을 알려 주시겠어요?";
                    case "COGNITIVE" -> "그럴 때가 있지요. 자녀분들께 말씀드려서 함께 가까운 치매안심센터 검진을 알아볼게요.";
                    case "ISOLATION" -> "많이 힘드셨겠어요. 자녀분들께 오늘 꼭 연락드리라고 전했어요."
                            + (heard.title() != null && heard.title().contains("힘드신") ? " 힘드시면 언제든 109에 전화하시면 이야기를 들어 드려요." : "");
                    case "FRACTURE" -> "많이 놀라셨죠. 억지로 일어나지 마시고 지금 바로 119에 전화하세요. 자녀분들께도 알렸어요.";
                    default -> "걱정되는 말씀이에요. 지금 바로 119에 전화하세요. 혼자 운전해서 가지 마시고요. 자녀분들께도 알렸어요.";
                };
                push(seniorId, "BUDDY", reply);
                return view(seniorId, List.of(), urgent);
            }
        }

        // 복지관 연결 질문에 말로 답하셨으면 (긴급·위험 신호가 아니면) 그 답으로 받는다
        if (social != null && social.waiting(seniorId)) {
            var r = social.answer(seniorId, said);
            push(seniorId, "BUDDY", r.text());
            return view(seniorId, r.quick(), false);
        }

        // 마음 체크 질문에 말로 답하셨으면 (긴급·위험 신호가 아니면) 그 답으로 받는다
        if (mood != null && mood.waiting(seniorId)) {
            push(seniorId, "BUDDY", mood.answer(seniorId, said));
            return view(seniorId, List.of(), false);
        }

        Answer a = ask(seniorId, said);
        push(seniorId, "BUDDY", a.reply);

        // 3. 추세 신호는 쌓아 두고 기준을 넘으면 관찰로
        if (TREND.contains(a.signal)) {
            memory.addSignal(seniorId, a.signal, said);
            trend(seniorId, a.signal);
        }
        // 다음 안부전화·봄이 대화에서 이어 물어볼 것
        if (!a.followUp.isBlank()) memory.add(seniorId, ParentMemory.Source.CHAT, "말씀: " + said, List.of(a.followUp));

        // 2. 확인: 전할 말이 있으면 부모님께 먼저 묻는다
        if (!a.relay.isBlank()) {
            pending.put(seniorId, a.relay);
            return view(seniorId, List.of("응, 전해 줘", "괜찮아"), false);
        }
        return view(seniorId, List.of(), false);
    }

    /** '응, 전해 줘' (text 가 비면 봄이가 제안한 말) 또는 '자녀에게 전할 말'로 직접 쓴 말 */
    public synchronized BuddyView relay(long seniorId, String text) {
        String msg = text == null || text.isBlank() ? pending.remove(seniorId) : text.strip();
        pending.remove(seniorId);
        if (msg == null || msg.isBlank()) return view(seniorId, List.of(), false);
        addRelay(seniorId, "전할 말", msg);
        care.note(seniorId, "말벗 봄이", "어머님이 전해 달라고 하심: " + msg);
        push(seniorId, "BUDDY", "자녀분들께 전해 드렸어요.");
        return view(seniorId, List.of(), false);
    }

    /** '괜찮아' */
    public synchronized BuddyView decline(long seniorId) {
        pending.remove(seniorId);
        push(seniorId, "BUDDY", "네, 알겠어요. 또 이야기하고 싶으시면 언제든 불러 주세요.");
        return view(seniorId, List.of(), false);
    }

    /** 자녀 앱: 봄이가 전한 말 (최신순) */
    public List<Relay> relays(long seniorId) {
        return List.copyOf(relays.getOrDefault(seniorId, new ConcurrentLinkedDeque<>()));
    }

    public void reset() { chats.clear(); relays.clear(); pending.clear(); trendSent.clear(); }

    // ---- 추세 ----

    private void trend(long seniorId, String kind) {
        List<ParentMemory.Signal> week = memory.signals(seniorId, kind, 7);
        if (week.size() < TREND_COUNT) return;
        if (!profiles.consent(seniorId).callSummary()) return; // 대화 내용이 자녀에게 가는 일이라 동의가 있어야 한다
        String key = seniorId + ":" + kind;
        LocalDateTime last = trendSent.get(key);
        if (last != null && last.isAfter(LocalDateTime.now().minusDays(7))) return;
        trendSent.put(key, LocalDateTime.now());
        String quotes = String.join(" / ", week.stream().limit(3).map(s -> "\"" + cut(s.quote(), 30) + "\"").toList());
        addRelay(seniorId, "관찰", "이번 주 " + week.size() + "번 " + TREND_LABEL.get(kind) + ": " + quotes
                + ". 진단은 아니에요. 평소와 다른지 살펴봐 주시고, 이어지면 진료 상담을 권해요.");
        care.note(seniorId, "말벗 봄이", "관찰: " + TREND_LABEL.get(kind) + " (7일 " + week.size() + "번)");
    }

    // ---- 봄이 답 ----

    record Answer(String reply, String signal, String relay, String followUp) {}

    private Answer ask(long seniorId, String said) {
        if (llmOn) {
            String raw = llm.generateJson(model, SYSTEM, prompt(seniorId, said), Duration.ofSeconds(10));
            Answer a = parse(raw);
            if (a != null) return a;
        }
        return fallback(said);
    }

    private static final String SYSTEM = """
            너는 혼자 사시는 어르신의 말벗 '봄이'다. 매일 오는 AI 안부전화와 같은 목소리이고, '최근 이야기'를 기억하고 이어서 말한다.
            규칙: 해요체로 1~2문장, 쉬운 말. 진단·약 처방·의학적 판단은 하지 않는다. 걱정되는 말에는 공감하고 한 가지만 되묻는다.
            이름은 부르지 않는다. 자녀는 '자녀분'이라고 부른다. 옛날 노래나 두뇌 퀴즈를 청하시면 즐겁게 함께한다.
            JSON 하나만 답한다:
            {"reply":"봄이 답",
             "signal":"NONE|PAIN|SLEEP|MEDICINE|MEAL|MOOD|SCHEDULE|CONFUSION|AGITATION|ISOLATION 중 하나",
             "relay":"통증·잠·약·식사·일정처럼 자녀가 알면 좋을 일이면 자녀에게 전할 한 문장(어르신 말을 그대로 요약), 아니면 빈 문자열",
             "followUp":"다음 안부전화에서 이어 물어볼 짧은 말(예: 무릎 통증), 없으면 빈 문자열"}
            relay 가 있으면 reply 끝에 '자녀분께 전해 드릴까요?'를 붙인다.
            CONFUSION=없는 사람·일을 말하거나 시간·장소를 헷갈림, AGITATION=초조·불안·안절부절, ISOLATION=외롭다·아무도 없다·말할 사람이 없다.
            """;

    private String prompt(long seniorId, String said) {
        StringBuilder b = new StringBuilder();
        List<ParentMemory.Note> notes = memory.recent(seniorId, 6);
        if (!notes.isEmpty()) {
            b.append("최근 이야기:\n");
            for (ParentMemory.Note n : notes) {
                b.append("- ").append(n.source() == ParentMemory.Source.CALL ? "안부전화: " : "말벗: ").append(n.text());
                if (!n.concerns().isEmpty()) b.append(" (이어 물을 것: ").append(String.join(", ", n.concerns())).append(')');
                b.append('\n');
            }
        }
        b.append("\n지금까지 대화:\n");
        List<Msg> msgs = new ArrayList<>(chat(seniorId));
        for (Msg m : msgs.subList(Math.max(0, msgs.size() - 10), msgs.size())) {
            b.append(m.who().equals("PARENT") ? "어르신: " : "봄이: ").append(m.text()).append('\n');
        }
        b.append("\n어르신의 마지막 말에 답하라.");
        return b.toString();
    }

    private Answer parse(String raw) {
        if (raw == null) return null;
        try {
            int s = raw.indexOf('{'), e = raw.lastIndexOf('}');
            if (s < 0 || e <= s) return null;
            JsonNode n = json.readTree(raw.substring(s, e + 1));
            String reply = n.path("reply").asText("").strip();
            if (reply.isEmpty() || reply.length() > 200) return null;
            String relay = n.path("relay").asText("").strip();
            // 버튼('응, 전해 줘')이 뜨면 봄이 말에도 묻는 말이 있어야 한다
            if (!relay.isEmpty() && !reply.contains("전해")) reply = reply + " 자녀분께 전해 드릴까요?";
            return new Answer(reply, n.path("signal").asText("NONE").strip().toUpperCase(), relay, n.path("followUp").asText("").strip());
        } catch (Exception ex) {
            return null;
        }
    }

    /** Gemini 없이: 키워드로 고르고 정해진 문장으로 답한다 */
    static Answer fallback(String said) {
        String t = said.replace(" ", "");
        if (has(t, "아파", "아프", "쑤셔", "쑤시", "결려", "저려", "욱신"))
            return new Answer("많이 불편하시겠어요. 어디가 언제부터 그러세요? 자녀분께 전해 드릴까요?", "PAIN", "몸이 불편하다고 하셨어요: \"" + said + "\"", "몸 불편한 곳");
        if (has(t, "잠이", "못자", "잠을", "깼"))
            return new Answer("잠이 안 오시면 많이 답답하시겠어요. 자녀분께 요즘 잠을 설치신다고 전해 드릴까요?", "SLEEP", "요즘 잠을 설치신대요: \"" + said + "\"", "잠");
        if (has(t, "약을", "약안", "깜빡"))
            return new Answer("약 챙기기가 번거로우시죠. 자녀분께 전해 드릴까요?", "MEDICINE", "약 이야기를 하셨어요: \"" + said + "\"", "약 챙기기");
        if (has(t, "병원", "예약", "검진"))
            return new Answer("병원 가시는 날이 있으시군요. 자녀분께 전해 드릴까요?", "SCHEDULE", "병원 일정 이야기를 하셨어요: \"" + said + "\"", "병원 일정");
        if (has(t, "외로", "아무도", "혼자", "심심", "말할사람"))
            return new Answer("봄이가 있잖아요. 오늘은 무슨 이야기 해 볼까요?", "ISOLATION", "", "");
        if (has(t, "누가들어", "누가집에", "들어왔다", "누가왔", "도둑", "훔쳐", "여기가어디", "돌아가신"))
            return new Answer("그러셨어요? 많이 놀라셨겠어요. 지금은 괜찮으세요?", "CONFUSION", "", "");
        if (has(t, "불안", "초조", "안절부절", "가슴이두근"))
            return new Answer("마음이 많이 불안하시군요. 천천히 숨 한번 크게 쉬어 볼까요?", "AGITATION", "", "");
        if (has(t, "노래"))
            return new Answer("좋아요! '고향의 봄' 같이 불러 볼까요? 나의 살던 고향은 꽃피는 산골~", "NONE", "", "");
        if (has(t, "퀴즈"))
            return new Answer("봄이가 문제 낼게요. '가는 말이 고와야 ○○ 말이 곱다', ○○에 들어갈 말은요?", "NONE", "", "");
        return new Answer("그러셨군요. 더 이야기해 주세요.", "NONE", "", "");
    }

    // ---- 내부 ----

    private Deque<Msg> chat(long seniorId) { return chats.computeIfAbsent(seniorId, k -> new ConcurrentLinkedDeque<>()); }

    private void push(long seniorId, String who, String text) {
        Deque<Msg> d = chat(seniorId);
        d.addLast(new Msg(who, text, LocalDateTime.now().format(HM)));
        while (d.size() > KEEP) d.pollFirst();
    }

    private void addRelay(long seniorId, String kind, String text) {
        Deque<Relay> d = relays.computeIfAbsent(seniorId, k -> new ConcurrentLinkedDeque<>());
        d.addFirst(new Relay(ids.incrementAndGet(), LocalDateTime.now().toString(), kind, text));
        while (d.size() > 30) d.pollLast();
    }

    private BuddyView view(long seniorId, List<String> quick, boolean emergency) {
        return new BuddyView(List.copyOf(chat(seniorId)), quick, pending.get(seniorId), emergency);
    }

    private static boolean has(String s, String... keys) { for (String k : keys) if (s.contains(k)) return true; return false; }

    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + "…"; }
}
