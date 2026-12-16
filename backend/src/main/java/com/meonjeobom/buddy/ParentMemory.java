package com.meonjeobom.buddy;

import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * 부모님별 '최근 이야기'. AI 안부전화와 말벗 봄이가 같이 쓰고 같이 읽는다.
 * - 통화가 끝나면 CheckAgent 가 요약·걱정을 적는다 → 봄이가 "아침에 무릎 쑤신다고 하셨죠"로 이어 간다
 * - 봄이 대화에서 이어 물어볼 것이 생기면 적는다 → 다음 안부전화 때 통화사에 안내(CallContext)로 넘긴다
 * 메모리에만 둔다 (서버를 끄면 사라짐). 다른 상태와 같이 나중에 DB로 옮긴다.
 */
@Component
public class ParentMemory {

    public enum Source { CALL, CHAT }

    /** concerns: 이어서 여쭤볼 것 (예: "무릎이 쑤심") */
    public record Note(LocalDateTime at, Source source, String text, List<String> concerns) {}

    /** 추세를 보는 신호 (초조·혼란·고립). quote 는 부모님이 하신 말 그대로 */
    public record Signal(LocalDateTime at, String kind, String quote) {}

    private static final int KEEP = 30;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("M/d HH:mm");

    private final Map<Long, Deque<Note>> notes = new ConcurrentHashMap<>();
    private final Map<Long, Deque<Signal>> signals = new ConcurrentHashMap<>();

    /** 부모님 등록 해제 */
    public void forget(long seniorId) {
        notes.remove(seniorId);
        signals.remove(seniorId);
    }

    public void add(long seniorId, Source source, String text, List<String> concerns) {
        if ((text == null || text.isBlank()) && (concerns == null || concerns.isEmpty())) return;
        Deque<Note> d = notes.computeIfAbsent(seniorId, k -> new ConcurrentLinkedDeque<>());
        d.addFirst(new Note(LocalDateTime.now(), source, text == null ? "" : text.strip(),
                concerns == null ? List.of() : concerns.stream().filter(c -> c != null && !c.isBlank()).map(String::strip).toList()));
        while (d.size() > KEEP) d.pollLast();
    }

    /** 최신순 */
    public List<Note> recent(long seniorId, int n) {
        return notes.getOrDefault(seniorId, new ConcurrentLinkedDeque<>()).stream().limit(n).toList();
    }

    /** 최근 이틀 안의 이어 물어볼 것 (최신 먼저, 중복 없이 최대 5개) */
    public List<String> followUps(long seniorId) {
        LocalDateTime since = LocalDateTime.now().minusDays(2);
        Set<String> out = new LinkedHashSet<>();
        for (Note n : recent(seniorId, KEEP)) {
            if (n.at().isBefore(since)) break;
            out.addAll(n.concerns());
            if (out.size() >= 5) break;
        }
        return out.stream().limit(5).toList();
    }

    /** 다음 안부전화에 붙일 안내. 이어 물어볼 것이 없으면 null (평소 대본 그대로) */
    public String callBrief(long seniorId) {
        List<String> f = followUps(seniorId);
        if (f.isEmpty()) return null;
        StringBuilder b = new StringBuilder("[이번 통화 참고] 최근 어르신과 나눈 이야기에서 이어서 여쭤볼 것이 있습니다.\n");
        for (Note n : recent(seniorId, 6)) {
            if (n.text().isBlank()) continue;
            b.append("- ").append(n.at().format(WHEN)).append(n.source() == Source.CALL ? " 안부전화: " : " 말벗 대화: ").append(n.text()).append('\n');
        }
        b.append("이어 물어볼 것: ").append(String.join(", ", f)).append('\n');
        b.append("평소 안부 질문을 하면서 이 중 한두 가지를 자연스럽게 \"지난번에 ~라고 하셨는데 지금은 어떠세요?\"처럼 여쭤보세요. ")
                .append("진단하거나 겁주는 말은 하지 마세요.");
        return b.toString();
    }

    public void addSignal(long seniorId, String kind, String quote) {
        Deque<Signal> d = signals.computeIfAbsent(seniorId, k -> new ConcurrentLinkedDeque<>());
        d.addFirst(new Signal(LocalDateTime.now(), kind, quote));
        while (d.size() > 100) d.pollLast();
    }

    /** 최근 days일 동안 이 종류 신호 (최신순) */
    public List<Signal> signals(long seniorId, String kind, int days) {
        LocalDateTime since = LocalDateTime.now().minusDays(days);
        List<Signal> out = new ArrayList<>();
        for (Signal s : signals.getOrDefault(seniorId, new ConcurrentLinkedDeque<>())) {
            if (s.at().isBefore(since)) break;
            if (s.kind().equals(kind)) out.add(s);
        }
        return out;
    }

    public void reset() { notes.clear(); signals.clear(); }
}
