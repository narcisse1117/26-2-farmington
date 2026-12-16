package com.meonjeobom.push;

import java.util.Optional;

/** Firebase 전화 인증: 앱이 받은 ID 토큰을 확인하고 인증된 번호를 돌려준다 (010xxxxxxxx 꼴) */
public interface PhoneTokenVerifier {
    boolean enabled();

    Optional<String> verifiedPhone(String idToken);
}
