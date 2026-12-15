package com.meonjeobom.account;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.CareService;
import com.meonjeobom.external.KakaoGeo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 자녀가 부모님 집 주소를 넣으면 좌표·행정동이 붙어 관제 지도에 뜬다 */
@SpringBootTest(properties = "care.auto-call=false")
@AutoConfigureMockMvc
@DirtiesContext
class ParentAddressTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CareService care;
    @MockitoBean KakaoGeo geo;

    long guardian() throws Exception {
        String res = mvc.perform(post("/api/accounts/guardians").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"이도윤\",\"phone\":\"010-5555-6666\"}")).andReturn().getResponse().getContentAsString();
        return json.readTree(res).get("guardianId").asLong();
    }

    @Test
    void 주소만_넣어도_동과_좌표가_붙는다() throws Exception {
        when(geo.find(anyString())).thenReturn(Optional.of(new KakaoGeo.Place(37.5612, 126.9947, "중구", "필동")));
        long gid = guardian();
        String res = mvc.perform(post("/api/accounts/guardians/" + gid + "/parents").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"이영희\",\"title\":\"어머님\",\"phone\":\"010-3333-4444\",\"address\":\"서울 중구 퇴계로 100\",\"careService\":\"NONE\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode p = json.readTree(res);
        assertThat(p.get("dong").asText()).isEqualTo("필동");
        var hv = care.household(p.get("seniorId").asLong());
        assertThat(hv.lat()).isEqualTo(37.5612);
        assertThat(hv.lng()).isEqualTo(126.9947);
    }

    @Test
    void 동도_주소도_못_찾으면_다시_넣게_한다() throws Exception {
        when(geo.find(anyString())).thenReturn(Optional.empty());
        long gid = guardian();
        mvc.perform(post("/api/accounts/guardians/" + gid + "/parents").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"이영희\",\"phone\":\"010-3333-4445\",\"address\":\"아무데나\",\"careService\":\"NONE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("사시는 동이나 집 주소를 넣어 주세요"));
    }
}
