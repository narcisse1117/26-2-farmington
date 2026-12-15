package com.meonjeobom.agent;

import com.google.genai.Client;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring AI(Google GenAI)가 쓰는 Gemini 클라이언트.
 * 자동 설정은 키가 비면 서버 시작을 막으므로 직접 만든다.
 * 키가 없으면 자리표시 키로 만들어 서버는 뜨고, 실제 호출만 실패한다.
 */
@Configuration
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    @Bean
    Client googleGenAiClient(@Value("${gemini.api-key:}") String apiKey) {
        if (apiKey.isBlank()) {
            log.warn("GEMINI_API_KEY 없음: 에이전트 LLM 호출은 실패합니다 (.env 에 키를 넣으세요)");
            return Client.builder().apiKey("no-key").build();
        }
        return Client.builder().apiKey(apiKey).build();
    }
}
