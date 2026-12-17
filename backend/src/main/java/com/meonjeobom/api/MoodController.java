package com.meonjeobom.api;

import com.meonjeobom.incident.MoodCheck;
import com.meonjeobom.incident.data.Profiles;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 실종 뒤 마음 체크 (치료·회복): 자녀는 진행만 본다 (답 내용 없이 며칠째·힘든 날 수) · 시연용 하루 넘기기 */
@RestController
@RequestMapping("/api")
public class MoodController {
    private final MoodCheck mood;
    private final Profiles profiles;

    public MoodController(MoodCheck mood, Profiles profiles) { this.mood = mood; this.profiles = profiles; }

    @GetMapping("/guardian/parents/{seniorId}/mood-check")
    public MoodCheck.Status status(@PathVariable long seniorId) { return mood.status(seniorId); }

    /** 시연: 마음 체크를 하루 넘긴다 (봄이가 다음 날 질문을 다시 함) */
    @PostMapping("/ops/demo/mood-next-day")
    public Map<String, Object> nextDay() {
        long id = profiles.demoSeniorId();
        boolean ok = mood.demoNextDay(id);
        return Map.of("moved", ok, "status", mood.status(id));
    }
}
