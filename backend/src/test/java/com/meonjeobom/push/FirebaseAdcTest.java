package com.meonjeobom.push;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * 키 파일 대신 VM의 서비스 계정(ADC)을 쓰는 길. 조직 정책으로 키 파일을 못 만들 때 FIREBASE_CREDENTIALS=adc.
 * VM 밖(테스트·노트북)에는 ADC가 없으니 꺼진 채로 서버가 그대로 떠야 한다.
 */
class FirebaseAdcTest {

    @Test
    void adc가_없으면_조용히_꺼진다() {
        assertThatCode(() -> new FirebaseGateway("adc", "")).doesNotThrowAnyException();
        FirebaseGateway g = new FirebaseGateway("ADC", "demo-project");
        assertThat(g.enabled()).isFalse();
        assertThat(g.send(java.util.List.of("t"), new PushSender.Push("제목", "내용", "t", java.util.Map.of()))).isEmpty();
    }

    @Test
    void 비어_있으면_꺼진다() {
        assertThat(new FirebaseGateway("", "").enabled()).isFalse();
        assertThat(new FirebaseGateway("/없는/파일.json", "").enabled()).isFalse();
    }
}
