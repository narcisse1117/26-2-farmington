package com.meonjeobom.api;

import com.meonjeobom.external.MapLive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관제 지도.
 * 고정 레이어(치매안심센터, 119, 파출소, 장기요양기관, 한파쉼터, 응급실 위치, 보행노인 사고 다발지역, 행정동)는
 * 정적 파일 /data/*.json 으로 준다 (data-test/build_layers.py 로 만듦).
 * 여기서는 5분마다 바뀌는 값만 준다.
 */
@RestController
@RequestMapping("/api/map")
@RequiredArgsConstructor
public class MapController {
    private final MapLive live;

    /** 응급실 실시간 가용병상(서울) + 실종경보 건수(치매 따로). 5분 캐시 */
    @GetMapping("/live")
    public MapLive.Live live() { return live.now(); }
}
