package com.meonjeobom.account;

import java.util.List;

/** 가족 연결 API가 주고받는 모양 */
public final class Views {
    private Views() {}

    /** 부모님 등록 요청. title: 부르는 말(어머님·아버님), careService: NONE · CUSTOM_CARE · EQUIPMENT */
    public record ParentRequest(String name, String title, String phone, String dong, String address,
                                String relation, Senior.Using careService) {}

    /** linkCode: 부모님 앱에 넣는 네 자리 · inviteCode: 형제 초대 번호 · status: 자녀 홈 상태 카드 값 */
    public record Parent(long seniorId, String name, String dong, String address, String relation, boolean linked,
                         String linkCode, String inviteCode, String careService, List<String> callTimes, String status) {}

    public record Guardian(long guardianId, String name, List<Parent> parents) {}

    /** token: 부모님 폰이 앞으로 쓸 로그인 토큰 (한 번만 내려 줌) */
    public record Linked(long seniorId, String name, String token) {}

    public record Helper(long helperId, String name, String role, String dong, int households) {}
}
