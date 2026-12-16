package com.meonjeobom.api;

import com.meonjeobom.care.CareException;
import com.meonjeobom.external.KakaoGeo;
import com.meonjeobom.security.OpsLoginController;
import com.meonjeobom.security.Throttle;
import com.meonjeobom.security.TooMany;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 주소 검색 (카카오 로컬). 키는 서버에만 있고 앱은 이 API만 부른다. 오타 주소 대신 실제 주소를 골라 넣게 */
@RestController
@RequiredArgsConstructor
public class AddressController {
    private final KakaoGeo kakao;
    private final Throttle perIp = new Throttle(60, 60); // 한 주소에서 1분에 60번

    @GetMapping("/api/catalog/address")
    public ResponseEntity<?> search(@RequestParam(defaultValue = "") String q, HttpServletRequest http) {
        String query = q.strip();
        if (query.length() < 2 || query.length() > 60) throw new CareException("주소를 두 글자 이상 넣어 주세요");
        if (!kakao.enabled()) return ResponseEntity.status(503).body(Map.of("error", "주소 검색을 쓸 수 없어요. 직접 적어 주세요"));
        String ip = OpsLoginController.clientIp(http);
        if (perIp.fail(ip)) throw new TooMany("잠시 뒤에 다시 찾아 주세요");
        try {
            List<KakaoGeo.Address> found = kakao.search(query);
            return ResponseEntity.ok(found);
        } catch (RuntimeException e) {
            return ResponseEntity.status(503).body(Map.of("error", "주소 검색이 잠시 안 돼요. 직접 적어 주세요"));
        }
    }
}
