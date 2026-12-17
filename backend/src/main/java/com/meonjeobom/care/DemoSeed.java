package com.meonjeobom.care;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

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
        List<Household> all = new ArrayList<>(core());
        all.addAll(area());
        return all;
    }

    private static List<Household> core() {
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

    // ---------- 관제 화면이 실제 구청처럼 보이게 깔아 두는 관할 가구 (시연용, 지어낸 값) ----------
    // 전화 번호가 없어 실제 전화는 가지 않는다 (CallScheduler 는 번호 등록 가구와 시연 가구 1번에만 건다).
    // 안부전화 시간도 비워 두어 자동으로 무응답이 쌓이지 않는다. 상태와 마지막 통화는 오늘 아침 안부전화를 가정한 값.

    /** 중구 15개 동 한가운데 좌표와 독거노인 수 비중 (행정동 경계·서울 독거노인 현황에서 뽑음) */
    private static final Object[][] DONGS = {
            {"소공동", 37.56430, 126.97436, 1}, {"회현동", 37.55697, 126.97671, 2}, {"명동", 37.56373, 126.98436, 1},
            {"필동", 37.55680, 126.99385, 2}, {"장충동", 37.55561, 127.00228, 2}, {"광희동", 37.56521, 127.00363, 2},
            {"을지로동", 37.56664, 126.99649, 1}, {"신당5동", 37.56358, 127.02201, 3}, {"황학동", 37.56842, 127.02080, 3},
            {"중림동", 37.55732, 126.96596, 3}, {"신당동", 37.56575, 127.01378, 3}, {"다산동", 37.55470, 127.00826, 3},
            {"약수동", 37.54984, 127.01024, 4}, {"청구동", 37.55686, 127.01499, 3}, {"동화동", 37.56059, 127.01867, 2}};
    private static final String[] SUR = {"김", "이", "박", "최", "정", "강", "조", "윤", "장", "임", "한", "오", "서", "신", "권", "황", "안", "송"};
    private static final String[] MOM = {"영자", "순이", "옥순", "말순", "정숙", "춘자", "복순", "금순", "덕희", "점례", "순례", "분이", "양순", "길자", "경자", "옥자"};
    private static final String[] DAD = {"만수", "춘식", "길동", "영철", "상호", "재복", "봉수", "덕수", "광식", "판석"};
    private static final String[] KID = {"지훈", "수진", "민호", "은영", "현우", "지영", "성민", "혜진", "준호", "미경", "동현", "소영"};
    private static final String[] CONCERN = {"무릎이 쑤신다고 하심", "입맛이 없다고 하심", "잠을 잘 못 주무신다고 하심", "약을 하루 거르셨다고 하심"};

    /** 위기가구 발굴 정보 중 흔한 것 (모의). 실제 값이 아님을 화면에서도 "(모의)"로 보인다 */
    static final String[] CRISIS = {"단전 (모의)", "단수 (모의)", "가스 공급 중단 (모의)", "건강보험료 체납 (모의)", "통신비 체납 (모의)", "공동주택 관리비 체납 (모의)"};

    static List<Household> area() {
        Random r = new Random(20261218L); // 매번 같은 가구가 나오게
        Random rc = new Random(20261219L); // 모의 위기정보 (위 가구 배치에 영향 없게 따로)
        LocalDate today = LocalDate.now();
        List<Household> out = new ArrayList<>();
        long id = 9001, kid = 90001, helper = 99001;
        for (Object[] d : DONGS) {
            String dong = (String) d[0];
            double lat = (double) d[1], lng = (double) d[2];
            for (int i = 0; i < (int) d[3]; i++) {
                boolean mom = r.nextInt(10) < 7;
                String sur = SUR[r.nextInt(SUR.length)];
                String name = sur + (mom ? MOM[r.nextInt(MOM.length)] + " 어머님" : DAD[r.nextInt(DAD.length)] + " 아버님");
                Household h = new Household(id++, name, dong, dong + " " + (1 + r.nextInt(12)) + "통",
                        List.of(new Person(kid++, sur + KID[r.nextInt(KID.length)], r.nextBoolean() ? "딸" : "아들")),
                        new Person(helper++, SUR[r.nextInt(SUR.length)] + "통장", "통장"), "")
                        .at(lat + (r.nextDouble() - .5) * .006, lng + (r.nextDouble() - .5) * .008);
                int roll = r.nextInt(100);
                LocalDateTime morning = today.atTime(7, r.nextInt(50));
                if (roll < 72) { // 평소와 같음
                    h.state = HouseholdState.NORMAL;
                    h.lastCall = new CallRecord(morning, true, "평소와 같음", List.of());
                    h.lastActivity = morning;
                } else if (roll < 84) { // 살펴볼 점
                    h.state = HouseholdState.CONCERN;
                    h.lastCall = new CallRecord(morning, true, CONCERN[r.nextInt(CONCERN.length)], List.of());
                    h.lastActivity = morning;
                } else if (roll < 92) {
                    h.state = HouseholdState.OUTING;
                    h.lastActivity = morning.minusHours(14);
                } // 나머지: 오늘 전화 전
                if (rc.nextInt(100) < 15) {
                    List<String> c = new ArrayList<>(List.of(CRISIS));
                    java.util.Collections.shuffle(c, rc);
                    h.setCrisis(c.subList(0, 1 + rc.nextInt(2)));
                }
                out.add(h);
            }
        }
        return out;
    }
}
