package com.meonjeobom.account;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 자녀(GUARDIAN) 또는 당번(HELPER). 휴대폰 번호가 같으면 같은 사람 (문자 인증은 해커톤이라 생략) */
@Entity
@Table(name = "account")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Account {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING)
    private Kind kind;
    private String name;
    private String phone;
    /** 당번: 통장 / 이웃 */
    private String role;
    /** 당번이 맡은 동 */
    private String dong;
    private LocalDateTime createdAt;

    public enum Kind { GUARDIAN, HELPER }

    Account(Kind kind, String name, String phone, String role, String dong) {
        this.kind = kind;
        this.name = name;
        this.phone = phone;
        this.role = role;
        this.dong = dong;
        this.createdAt = LocalDateTime.now();
    }
}
