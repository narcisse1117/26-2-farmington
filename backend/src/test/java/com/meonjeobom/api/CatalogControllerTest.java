package com.meonjeobom.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CatalogControllerTest {
    private final CatalogController c;

    CatalogControllerTest() throws Exception { c = new CatalogController(new ObjectMapper()); }

    @Test
    void 지병은_흔히_부르는_이름과_코드로도_찾는다() {
        assertThat(c.conditions("당뇨", 12)).extracting(CatalogController.Item::name).contains("2형 당뇨병", "1형 당뇨병");
        assertThat(c.conditions("고지혈증", 12)).extracting(CatalogController.Item::name).containsExactly("이상지질혈증");
        assertThat(c.conditions("I10", 12)).extracting(CatalogController.Item::name).containsExactly("고혈압");
        assertThat(c.conditions("중풍", 12)).extracting(CatalogController.Item::name).contains("뇌경색", "뇌출혈");
    }

    @Test
    void 이름이_먼저_맞는_것이_앞에_온다() {
        // '치매'는 이름에 들어간 것(알츠하이머 치매·혈관성 치매)이 별칭만 맞는 것보다 앞
        assertThat(c.conditions("치매", 12).get(0).name()).contains("치매");
        assertThat(c.allergies("페니", 12).get(0).name()).isEqualTo("페니실린");
    }

    @Test
    void 알레르기는_별칭으로도_찾고_빈_검색은_앞에서부터() {
        assertThat(c.allergies("계란", 12)).extracting(CatalogController.Item::name).containsExactly("알류(달걀 등)");
        assertThat(c.allergies("항생제", 12)).hasSizeGreaterThanOrEqualTo(4);
        assertThat(c.allergies("", 5)).hasSize(5);
        assertThat(c.conditions("없는병이름", 12)).isEmpty();
    }
}
