package com.meonjeobom.medication;

import java.util.List;

/** 식약처 DUR 품목정보 API (공공데이터포털). 품목 이름으로 찾는다 */
public interface DurApi {
    /** 병용금기: a(찾은 약의 성분)와 함께 쓰면 안 되는 b(성분)와 이유 */
    record Pair(String a, String b, String why) {}

    List<Pair> taboo(String itemName);

    /** 노인주의 성분 */
    List<String> elderly(String itemName);
}
