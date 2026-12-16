package com.meonjeobom.incident.llm;

import com.meonjeobom.incident.Incident;
import com.meonjeobom.incident.Model.AgentKind;
import com.meonjeobom.incident.Model.Finding;
import com.meonjeobom.incident.engine.PlaybookRunner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gemini 는 설명 문장만 쓴다. 숫자는 코드가 계산한 것만 쓴다:
 * 답에 원래 없던 숫자가 하나라도 있으면 버리고 코드가 만든 문장(템플릿)을 그대로 쓴다.
 * 키가 없거나 DEMO_MODE 면 부르지 않는다. 이름·전화·주소는 보내지 않는다 (도구 결과 문장만 보낸다).
 */
@Component
public class Explainer implements PlaybookRunner.Polisher {
    private static final Logger log = LoggerFactory.getLogger(Explainer.class);
    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,.]*");

    private final ChatModel model;
    private final boolean enabled;

    public Explainer(ObjectProvider<ChatModel> model, @Value("${gemini.api-key:}") String key,
                     @Value("${demo.mode:false}") boolean demoMode, @Value("${incident.llm:true}") boolean llmOn) {
        this.model = model.getIfAvailable();
        this.enabled = this.model != null && !key.isBlank() && !demoMode && llmOn;
    }

    public boolean enabled() { return enabled; }

    @Override
    public String polish(Incident incident, AgentKind agent, String headline, List<Finding> findings) {
        if (!enabled || headline == null) return headline;
        StringBuilder facts = new StringBuilder(headline);
        for (Finding f : findings) facts.append("\n- ").append(f.text());
        String answer = ask("너는 어르신 사고 뒤 가족을 돕는 '" + agent.label + "' 담당이다. 아래 사실만 가지고 가족에게 보여 줄 한 문장(60자 이내, 해요체)을 써라. "
                + "숫자는 아래에 있는 것만 그대로 쓰고 새 숫자·새 사실을 만들지 마라. 따옴표 없이 문장만 답하라.\n사실:\n" + facts);
        if (answer == null) return headline;
        String line = answer.strip().replace("\n", " ");
        if (line.isEmpty() || line.length() > 90 || !numbersWithin(line, facts.toString())) return headline;
        return line;
    }

    /** 답에 나온 숫자가 전부 원문에 있는지 */
    public static boolean numbersWithin(String answer, String source) {
        Set<String> allowed = new HashSet<>();
        Matcher m = NUMBER.matcher(source);
        while (m.find()) allowed.add(m.group().replace(",", ""));
        Matcher a = NUMBER.matcher(answer);
        while (a.find()) if (!allowed.contains(a.group().replace(",", ""))) return false;
        return true;
    }

    /** 한 번 묻고 답을 받는다. 8초 안에 안 오거나 실패하면 null */
    public String ask(String prompt) {
        if (!enabled) return null;
        try {
            return CompletableFuture.supplyAsync(() -> model.call(prompt)).get(8, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("Gemini 호출 실패 → 템플릿 문장 사용: {}", e.toString());
            return null;
        }
    }
}
