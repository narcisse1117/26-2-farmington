package com.meonjeobom.care;

import java.util.List;

/**
 * 시연용 가구. 이름·주소는 지어낸 값이다 (실제 어르신 정보 아님).
 * 날씨 취약은 가입 문진 결과를 가정한 값이다. 1번(김순자)이 시연 전화를 받는 가구라 한파·폭염 둘 다 취약으로 둔다.
 * 1번은 실제 전화가 가는 가구라 안부전화 시간을 비워 둔다: 자녀 앱 설정에서 정하면 그 시각에 서버가 건다.
 * 좌표는 그 동 한가운데 근처로 잡은 값이다 (실제 집 위치 아님).
 * 가입 API가 생기면 이 파일 대신 가입 데이터로 채운다.
 */
final class DemoSeed {
    private DemoSeed() {}

    static List<Household> households() {
        return List.of(
                new Household(1, "김순자 어머님", "다산동", "다산동 3통", List.of(
                        new Person(101, "김민지", "딸"), new Person(102, "김민수", "아들")),
                        new Person(201, "박영철", "통장"), "").at(37.55491, 127.00861)
                        .vulnerable(Vulnerable.COLD, "난방비 부담").vulnerable(Vulnerable.HEAT, "에어컨 없음"),
                new Household(2, "이복남 어머님", "약수동", "약수동 7통", List.of(
                        new Person(103, "이정훈", "아들")),
                        new Person(202, "최은숙", "이웃"), "19:00").at(37.54962, 127.01055),
                new Household(3, "정말순 어머님", "황학동", "황학동 2통", List.of(
                        new Person(104, "정유진", "딸"), new Person(105, "정우성", "아들"), new Person(106, "정다은", "딸")),
                        new Person(203, "한상호", "통장"), "19:30").at(37.56818, 127.02046)
                        .vulnerable(Vulnerable.COLD, "오래된 주택·외풍"),
                new Household(4, "최영수 아버님", "신당동", "신당동 5통", List.of(
                        new Person(107, "최지훈", "아들")),
                        new Person(204, "오미경", "이웃"), "19:30").at(37.56601, 127.01342)
                        .vulnerable(Vulnerable.HEAT, "옥탑방"),
                new Household(5, "박금례 어머님", "청구동", "청구동 1통", List.of(
                        new Person(108, "박서연", "딸")),
                        new Person(205, "윤재석", "통장"), "20:00").at(37.55702, 127.01471));
    }
}
