package com.meonjeobom.push;

import java.util.List;
import java.util.Map;

/** 푸시 보내기 (FCM). 설정이 없으면 enabled()=false 이고 아무것도 보내지 않는다 */
public interface PushSender {
    boolean enabled();

    /** 보내고, 더는 쓸 수 없는 기기 토큰(앱 삭제 등)을 돌려준다 */
    List<String> send(List<String> tokens, Push push);

    /**
     * title·body: 잠금 화면에 보이는 글. 금액·병명·주소는 넣지 않는다.
     * tag: 같은 tag 는 기기에서 앞 알림을 바꿔 쓴다 (사고 하나에 알림이 쌓이지 않게).
     * data: 앱이 열 화면 (incidentId, seniorId)
     */
    record Push(String title, String body, String tag, Map<String, String> data) {}
}
