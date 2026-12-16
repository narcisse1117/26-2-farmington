package com.meonjeobom.location;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "care.auto-call=false")
@AutoConfigureMockMvc
class LocationFlowTest {
    @Autowired MockMvc mvc;
    @Autowired LocationService location;

    @AfterEach
    void reset() { location.forget(1); location.seedDemo(); }

    @Test
    void 시연_가구는_자녀_모두에게_예시_동선이_보인다() throws Exception {
        mvc.perform(get("/api/guardian/parents/1/location").param("guardianId", "102"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visible").value(true))
                .andExpect(jsonPath("$.trail.length()").value(greaterThan(3)))
                .andExpect(jsonPath("$.last.lat").exists())
                .andExpect(jsonPath("$.viewerNames", hasItems("김민지", "김민수", "김민서")));
    }

    @Test
    void 부모님이_고른_자녀만_지도를_본다() throws Exception {
        mvc.perform(put("/api/senior/1/location-share").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"on\":true,\"viewers\":[101,103]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.family[?(@.id==102)].canSee").value(false));
        mvc.perform(get("/api/guardian/parents/1/location").param("guardianId", "102"))
                .andExpect(jsonPath("$.visible").value(false))
                .andExpect(jsonPath("$.trail.length()").value(0))
                .andExpect(jsonPath("$.message", containsString("보여 주지 않기로")));
        mvc.perform(get("/api/guardian/parents/1/location").param("guardianId", "103"))
                .andExpect(jsonPath("$.visible").value(true));
        assertThat(location.viewers(1)).containsExactly(101L, 103L);
    }

    @Test
    void 끄면_위치를_받지_않고_쌓인_위치도_지운다() throws Exception {
        mvc.perform(put("/api/senior/1/location-share").contentType(MediaType.APPLICATION_JSON).content("{\"on\":false}"))
                .andExpect(jsonPath("$.on").value(false));
        assertThat(location.trailIfShared(1)).isEmpty();
        mvc.perform(post("/api/senior/1/location").contentType(MediaType.APPLICATION_JSON).content("{\"lat\":37.56,\"lng\":126.99}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/guardian/parents/1/location").param("guardianId", "101"))
                .andExpect(jsonPath("$.shared").value(false));
        // 다시 켜면 (고르지 않았으니) 자녀 모두, 새 위치부터 쌓인다
        mvc.perform(put("/api/senior/1/location-share").contentType(MediaType.APPLICATION_JSON).content("{\"on\":true}"))
                .andExpect(jsonPath("$.family[*].canSee", everyItem(is(true))));
        mvc.perform(post("/api/senior/1/location").contentType(MediaType.APPLICATION_JSON).content("{\"lat\":37.56,\"lng\":126.99,\"accuracy\":12}"))
                .andExpect(status().isOk());
        List<LocationService.Point> t = location.trailIfShared(1);
        assertThat(t).hasSize(1);
        assertThat(t.get(0).source()).isEqualTo("폰");
    }

    @Test
    void 가족이_아닌_자녀와_틀린_값은_막는다() throws Exception {
        mvc.perform(get("/api/guardian/parents/1/location").param("guardianId", "999")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/senior/1/location-share").contentType(MediaType.APPLICATION_JSON).content("{\"on\":true,\"viewers\":[999]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/senior/1/location").contentType(MediaType.APPLICATION_JSON).content("{\"lat\":137.0,\"lng\":126.99}"))
                .andExpect(status().isBadRequest());
    }
}
