package com.meonjeobom.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.external.KakaoGeo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 앱 1차 수정에 필요한 서버: 혈액형·장기요양 등급, 가족 설정(다시 걸기·연락 순서·넘기기), 주소 검색 */
@SpringBootTest(properties = {"care.auto-call=false", "kakao.rest-key="}) // PC .env 의 실제 키로 카카오를 부르지 않게
@AutoConfigureMockMvc
class FamilyExtrasTest {
    @Autowired MockMvc mvc;

    @Test
    void 혈액형과_장기요양_등급을_저장한다() throws Exception {
        mvc.perform(put("/api/guardian/parents/1/health").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"medicines\":[],\"conditions\":[],\"allergies\":[],\"hospital\":\"성모내과\",\"bloodType\":\"A형 Rh+\",\"careGrade\":\"3등급\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bloodType").value("A형 Rh+")).andExpect(jsonPath("$.careGrade").value("3등급"));
        mvc.perform(get("/api/guardian/parents/1/health")).andExpect(jsonPath("$.hospital").value("성모내과"));
        mvc.perform(put("/api/guardian/parents/1/health").contentType(MediaType.APPLICATION_JSON).content("{\"bloodType\":\"Z형\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/guardian/parents/1/health").contentType(MediaType.APPLICATION_JSON).content("{\"careGrade\":\"9등급\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 가족_설정을_바꾸고_읽는다() throws Exception {
        mvc.perform(get("/api/guardian/parents/1/settings")).andExpect(status().isOk())
                .andExpect(jsonPath("$.retryMinutes").isNumber()).andExpect(jsonPath("$.contactOrder.length()").value(3));
        mvc.perform(put("/api/guardian/parents/1/settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"retryMinutes\":30,\"contactOrder\":[103,101,102],\"handoffMinutes\":10}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.contactOrder[0]").value(103)).andExpect(jsonPath("$.contactNames[0]").value("김민서"));
        mvc.perform(put("/api/guardian/parents/1/settings").contentType(MediaType.APPLICATION_JSON).content("{\"retryMinutes\":7}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/guardian/parents/1/settings").contentType(MediaType.APPLICATION_JSON).content("{\"contactOrder\":[101,999,102]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/guardian/parents/1/settings")).andExpect(jsonPath("$.retryMinutes").value(30)).andExpect(jsonPath("$.handoffMinutes").value(10));
    }

    @Test
    void 주소_검색은_키가_없으면_503() throws Exception {
        mvc.perform(get("/api/catalog/address").param("q", "필동")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/catalog/address").param("q", "")).andExpect(status().isBadRequest());
    }

    @Test
    void 카카오_주소_응답을_고르기_좋게_바꾼다() throws Exception {
        String body = """
            {"documents":[
              {"address_name":"서울 중구 필동2가 1","x":"126.99","y":"37.56",
               "address":{"region_1depth_name":"서울","region_2depth_name":"중구","region_3depth_name":"필동2가","region_3depth_h_name":"필동"},
               "road_address":{"address_name":"서울 중구 필동로1길 30","building_name":"동국대학교"}}]}""";
        var list = KakaoGeo.parseAddresses(new ObjectMapper().readTree(body));
        assertThat(list).hasSize(1);
        assertThat(list.get(0).label()).isEqualTo("서울 중구 필동로1길 30 (동국대학교)");
        assertThat(list.get(0).region()).isEqualTo("서울 중구");
        assertThat(list.get(0).dong()).isEqualTo("필동");
    }
}
