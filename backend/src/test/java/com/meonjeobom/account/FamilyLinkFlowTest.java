package com.meonjeobom.account;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.CareService;
import com.meonjeobom.care.FamilyAnswer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 앱 가입 화면 순서대로: 자녀 가입 → 부모님 등록 → 부모님 앱 연결 → 형제 참여 → 당번 가입 → 무응답이면 그 당번에게 */
@SpringBootTest(properties = "care.auto-call=false")
@AutoConfigureMockMvc
@DirtiesContext
class FamilyLinkFlowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CareService care;
    @Autowired SeniorRepo seniors;

    JsonNode send(String url, String body) throws Exception {
        String res = mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(res);
    }

    @Test
    void 가족_연결_전체() throws Exception {
        JsonNode g = send("/api/accounts/guardians", "{\"name\":\"이도윤\",\"phone\":\"010-1111-2222\"}");
        long gid = g.get("guardianId").asLong();
        assertThat(gid).isGreaterThan(10000);
        // 같은 번호로 다시 가입하면 같은 계정
        assertThat(send("/api/accounts/guardians", "{\"name\":\"이도윤\",\"phone\":\"01011112222\"}").get("guardianId").asLong()).isEqualTo(gid);

        JsonNode p = send("/api/accounts/guardians/" + gid + "/parents",
                "{\"name\":\"이영희\",\"title\":\"어머님\",\"phone\":\"010-3333-4444\",\"dong\":\"필동\",\"address\":\"필동 2통\",\"relation\":\"아들\",\"careService\":\"NONE\"}");
        long sid = p.get("seniorId").asLong();
        String code = p.get("linkCode").asText(), invite = p.get("inviteCode").asText();
        assertThat(sid).isGreaterThan(1000);
        assertThat(code).matches("\\d{4}");
        assertThat(invite).hasSize(6);
        assertThat(p.get("linked").asBoolean()).isFalse();

        // 관제에 바로 뜬다 (당번 없는 동)
        var hv = care.household(sid);
        assertThat(hv.name()).isEqualTo("이영희 어머님");
        assertThat(hv.helper().name()).isEqualTo("미배정");
        assertThat(care.phoneOf(sid)).contains("01033334444");

        // 부모님 앱 연결
        JsonNode linked = send("/api/accounts/seniors/link", "{\"code\":\"" + code + "\"}");
        assertThat(linked.get("seniorId").asLong()).isEqualTo(sid);
        mvc.perform(post("/api/accounts/seniors/link").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"0000\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("연결 번호가 맞지 않아요"));

        // 형제 참여
        long g2 = send("/api/accounts/guardians", "{\"name\":\"이서윤\",\"phone\":\"010-5555-6666\"}").get("guardianId").asLong();
        send("/api/accounts/guardians/" + g2 + "/join", "{\"inviteCode\":\"" + invite.toLowerCase() + "\",\"relation\":\"딸\"}");
        assertThat(care.household(sid).guardians()).hasSize(2);

        // 당번 없을 때 무응답 → 가족 모두 못 함 → 관제 직접 연락
        care.callResult(sid, false, null, null, null);
        var c = care.openCaseOf(sid).orElseThrow();
        care.familyAnswer(c.id(), gid, FamilyAnswer.CANT);
        care.familyAnswer(c.id(), g2, FamilyAnswer.CANT);
        assertThat(care.caseView(c.id()).helperDeclined()).isTrue();

        // 필동 당번 가입 → 이 가구를 맡음, 다음 확인 건부터 당번에게
        JsonNode h = send("/api/accounts/helpers", "{\"name\":\"조통장\",\"phone\":\"010-7777-8888\",\"dong\":\"필동\",\"role\":\"통장\"}");
        assertThat(h.get("households").asInt()).isEqualTo(1);
        assertThat(care.household(sid).helper().name()).isEqualTo("조통장");
        care.opsClose(c.id(), null);
        care.callResult(sid, false, null, null, null);
        var c2 = care.openCaseOf(sid).orElseThrow();
        care.familyAnswer(c2.id(), gid, FamilyAnswer.CANT);
        care.familyAnswer(c2.id(), g2, FamilyAnswer.CANT);
        assertThat(care.helperRequests(h.get("helperId").asLong())).hasSize(1);

        // 안부전화 시간은 DB에 저장
        care.setCallTimes(sid, List.of("21:00", "07:00"));
        assertThat(seniors.findById(sid).orElseThrow().getCallTimes()).isEqualTo("07:00,21:00");

        // 시연 초기화해도 가입 가구는 남음
        care.reset();
        assertThat(care.household(sid).guardians()).hasSize(2);
        assertThat(care.callTimes(sid)).containsExactly("07:00", "21:00");

        // 자녀 로그인하면 등록한 부모님이 보인다
        JsonNode again = send("/api/accounts/guardians", "{\"name\":\"이서윤\",\"phone\":\"01055556666\"}");
        assertThat(again.get("parents").get(0).get("seniorId").asLong()).isEqualTo(sid);
        assertThat(again.get("parents").get(0).get("linked").asBoolean()).isTrue();
    }

    @Test
    void 장비있는_가구는_대상아님() throws Exception {
        long gid = send("/api/accounts/guardians", "{\"name\":\"박\",\"phone\":\"010-9999-0000\"}").get("guardianId").asLong();
        mvc.perform(post("/api/accounts/guardians/" + gid + "/parents").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"박순\",\"phone\":\"010-1234-0000\",\"dong\":\"명동\",\"careService\":\"EQUIPMENT\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/accounts/guardians").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\",\"phone\":\"123\"}"))
                .andExpect(status().isBadRequest());
    }
}
