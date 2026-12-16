package com.meonjeobom.account;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 부모님 (자녀가 등록). linkCode: 부모님 앱에 넣는 네 자리, inviteCode: 형제 초대 번호 */
@Entity
@Table(name = "senior")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Senior {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String phone;
    private String dong;
    private String address;
    /** 주소를 카카오로 바꾼 좌표. 못 찾으면 null */
    private Double lat;
    private Double lng;
    @Enumerated(EnumType.STRING)
    private Using careService;
    private String linkCode;
    private String inviteCode;
    private boolean linked;
    private String callTimes;
    private LocalDateTime createdAt;

    /** 이용 중인 서비스 (가입 때 확인) */
    public enum Using {
        NONE,          // 없음
        CUSTOM_CARE,   // 노인맞춤돌봄 (생활지원사 안부 확인과 겹치지 않게 조정)
        EQUIPMENT      // 응급안전안심 장비 → 대상 아님
    }

    Senior(String name, String phone, String dong, String address, Using careService, String linkCode, String inviteCode) {
        this.name = name;
        this.phone = phone;
        this.dong = dong;
        this.address = address;
        this.careService = careService;
        this.linkCode = linkCode;
        this.inviteCode = inviteCode;
        this.callTimes = "";
        this.createdAt = LocalDateTime.now();
    }

    void markLinked() { this.linked = true; }

    /** 폰을 바꾸는 등으로 다시 연결: 새 번호를 주고 연결 전으로 */
    void relink(String code) { this.linkCode = code; this.linked = false; }

    void locate(Double lat, Double lng) {
        this.lat = lat;
        this.lng = lng;
    }

    void setCallTimes(String callTimes) { this.callTimes = callTimes; }
}
