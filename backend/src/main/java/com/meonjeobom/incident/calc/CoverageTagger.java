package com.meonjeobom.incident.calc;

import com.meonjeobom.incident.Model.Coverage;

import java.util.ArrayList;
import java.util.List;

/** 담보 이름에서 뜻을 읽는다 (캡처에서 읽은 이름 그대로 들어오므로 코드 규칙으로 태그를 붙인다) */
public final class CoverageTagger {
    private CoverageTagger() {}

    public static final String CARE_DAY = "CARE_DAY";
    public static final String EXCLUDE_NURSING_HOSPITAL = "EXCLUDE_NURSING_HOSPITAL";
    public static final String INTEGRATED_WARD = "INTEGRATED_WARD";
    public static final String DISEASE_SURGERY = "DISEASE_SURGERY";
    public static final String INJURY_SURGERY = "INJURY_SURGERY";
    public static final String INJURY_DISABILITY = "INJURY_DISABILITY";
    public static final String FRACTURE_DX = "FRACTURE_DX";
    public static final String HOSPITAL_DAY = "HOSPITAL_DAY";

    public static Coverage tag(Coverage c) {
        if (c.tags() != null && !c.tags().isEmpty()) return c;
        return new Coverage(c.name(), c.amount(), c.unit(), tags(c.name()));
    }

    public static List<String> tags(String name) {
        String n = name == null ? "" : name.replace(" ", "");
        List<String> t = new ArrayList<>();
        if (n.contains("간호·간병통합") || n.contains("간호간병통합")) t.add(INTEGRATED_WARD);
        else if (n.contains("간병인")) t.add(CARE_DAY);
        if (n.contains("요양병원제외")) t.add(EXCLUDE_NURSING_HOSPITAL);
        if (n.contains("수술비")) t.add(n.contains("상해") ? INJURY_SURGERY : DISEASE_SURGERY);
        if (n.contains("후유장해")) t.add(INJURY_DISABILITY);
        if (n.contains("골절")) t.add(FRACTURE_DX);
        if (n.contains("입원일당") && t.isEmpty()) t.add(HOSPITAL_DAY);
        return List.copyOf(t);
    }
}
