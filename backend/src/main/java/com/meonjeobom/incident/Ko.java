package com.meonjeobom.incident;

/** 화면 문장용 한국어 도우미 */
public final class Ko {
    private Ko() {}

    /** 받침 보고 '으로/로'를 붙인다 (ㄹ 받침은 '로'). 한글로 끝나지 않으면 '(으)로' 대신 '로' */
    public static String ro(String word) {
        if (word == null || word.isEmpty()) return "";
        char c = word.charAt(word.length() - 1);
        if (c < 0xAC00 || c > 0xD7A3) return word + "로";
        int jong = (c - 0xAC00) % 28;
        return word + (jong == 0 || jong == 8 ? "로" : "으로");
    }

    /** 받침 보고 '이/가'를 붙인다. 끝의 괄호 설명("(무료)")은 건너뛰고 본다. 한글로 끝나지 않으면 '이' */
    public static String iGa(String word) {
        if (word == null || word.isEmpty()) return "";
        String core = word.replaceAll("\\s*\\([^)]*\\)\\s*$", "");
        if (core.isEmpty()) core = word;
        char c = core.charAt(core.length() - 1);
        if (c < 0xAC00 || c > 0xD7A3) return word + "이";
        return word + ((c - 0xAC00) % 28 == 0 ? "가" : "이");
    }

    /** 받침 보고 '은/는'을 붙인다. 한글로 끝나지 않으면 '은' */
    public static String eunNeun(String word) {
        if (word == null || word.isEmpty()) return "";
        char c = word.charAt(word.length() - 1);
        if (c < 0xAC00 || c > 0xD7A3) return word + "은";
        return word + ((c - 0xAC00) % 28 == 0 ? "는" : "은");
    }

    /** 응급실 이름: '재단법인○○재단' 같은 법인 이름을 떼고 병원 이름만 */
    public static String shortName(String name) {
        if (name == null) return null;
        String n = name.replaceFirst("^(재단법인|의료법인|학교법인|사회복지법인|사단법인)\\s*", "");
        int k = n.lastIndexOf("재단");
        if (k >= 0 && k + 2 < n.length() && n.length() - (k + 2) >= 3) n = n.substring(k + 2);
        return n.trim().isEmpty() ? name : n.trim();
    }
}
