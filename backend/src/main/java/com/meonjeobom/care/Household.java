package com.meonjeobom.care;

import lombok.Getter;

import java.time.LocalDateTime;
import java.util.List;

/** 관할 가구 한 곳 (어르신 한 분). 주소는 동·통까지만 둔다: 당번에게도 확인 요청과 주소만 간다. */
@Getter
public class Household {
    private final long id;
    private final String name;
    private final String dong;
    private final String address;
    private final List<Person> guardians;
    private final Person helper;
    private final String callTime;

    HouseholdState state = HouseholdState.WAITING;
    CallRecord lastCall;
    LocalDateTime updatedAt = LocalDateTime.now();

    public Household(long id, String name, String dong, String address, List<Person> guardians, Person helper, String callTime) {
        this.id = id;
        this.name = name;
        this.dong = dong;
        this.address = address;
        this.guardians = List.copyOf(guardians);
        this.helper = helper;
        this.callTime = callTime;
    }


    Person guardian(long guardianId) {
        return guardians.stream().filter(g -> g.id() == guardianId).findFirst()
                .orElseThrow(() -> new CareException("이 가구의 자녀가 아님: " + guardianId));
    }
}
