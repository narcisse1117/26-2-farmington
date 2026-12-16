package com.meonjeobom.location;

import com.meonjeobom.security.AppAuth;
import com.meonjeobom.security.Sessions;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 위치 공유.
 * 부모님 앱: 동의·보여 줄 자녀 고르기, 위치 보내기 / 자녀 앱: 지도 보기
 */
@RestController
@RequestMapping("/api")
public class LocationController {
    private final LocationService location;

    public LocationController(LocationService location) { this.location = location; }

    public record ShareBody(Boolean on, List<Long> viewers) {}
    public record PointBody(double lat, double lng, Double accuracy) {}

    @GetMapping({"/senior/{seniorId}/location-share", "/guardian/parents/{seniorId}/location-share"})
    public LocationService.ShareView share(@PathVariable long seniorId) { return location.shareView(seniorId); }

    /** 부모님만 바꾼다 (AppAuth: /api/senior/** 의 PUT 은 부모님 폰만) */
    @PutMapping("/senior/{seniorId}/location-share")
    public LocationService.ShareView saveShare(@PathVariable long seniorId, @RequestBody ShareBody b) {
        boolean on = b.on() != null ? b.on() : location.share(seniorId).on();
        return location.saveShare(seniorId, on, b.viewers());
    }

    @PostMapping("/senior/{seniorId}/location")
    public LocationService.Point report(@PathVariable long seniorId, @RequestBody PointBody b) {
        return location.report(seniorId, b.lat(), b.lng(), b.accuracy());
    }

    /** 로그인했으면 토큰의 자녀로, 아니면(시연 로그인) guardianId 로 본다 */
    @GetMapping("/guardian/parents/{seniorId}/location")
    public LocationService.MapView view(@PathVariable long seniorId, @RequestParam(defaultValue = "101") long guardianId, HttpServletRequest req) {
        Sessions.Identity me = AppAuth.identity(req);
        long gid = me != null && me.kind() == Sessions.Kind.GUARDIAN ? me.guardianId() : guardianId;
        return location.view(seniorId, gid);
    }
}
