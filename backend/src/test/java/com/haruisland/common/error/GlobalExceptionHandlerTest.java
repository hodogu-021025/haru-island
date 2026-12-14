package com.haruisland.common.error;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** 공통 예외 처리기가 각 경우를 우리 에러 형식으로 바꾸는지 확인한다. 테스트용 API(/api/_probe)를 쓴다. */
@IntegrationTest
@WithAuthUser
class GlobalExceptionHandlerTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("요청 본문의 입력값 오류는 400 INVALID_INPUT이고 어느 입력칸인지 알려 준다")
    void invalidBody() throws Exception {
        mockMvc.perform(post("/api/_probe/body")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
                .andExpect(jsonPath("$.fieldErrors[0].message").isNotEmpty());
    }

    @Test
    @DisplayName("JSON 형식이 틀리면 400 INVALID_INPUT이다")
    void malformedJson() throws Exception {
        mockMvc.perform(post("/api/_probe/body")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("시간대가 없는 시각은 400 INVALID_INPUT이다")
    void instantWithoutZone() throws Exception {
        mockMvc.perform(post("/api/_probe/body")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"a\", \"at\": \"2026-12-03T19:00:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("시간대가 있는 시각은 UTC로 받아서 UTC로 돌려준다")
    void instantWithZone() throws Exception {
        mockMvc.perform(post("/api/_probe/body")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"a\", \"at\": \"2026-12-03T19:00:00+09:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.at").value("2026-12-03T10:00:00Z"));
    }

    @Test
    @DisplayName("빠진 파라미터와 타입이 안 맞는 파라미터는 400 INVALID_INPUT이다")
    void badParameter() throws Exception {
        mockMvc.perform(get("/api/_probe/param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/_probe/param").param("size", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("지원하지 않는 메서드는 405이고 받는 메서드를 Allow 헤더로 알려 준다")
    void methodNotAllowed() throws Exception {
        mockMvc.perform(post("/api/_probe/param"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(header().string("Allow", containsString("GET")));
    }

    @Test
    @DisplayName("BusinessException은 그 에러 코드의 상태와 문구로 응답한다")
    void businessException() throws Exception {
        mockMvc.perform(get("/api/_probe/business"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROBE_REJECTED"))
                .andExpect(jsonPath("$.message").value("상황에 맞는 문구"));
    }

    @Test
    @DisplayName("DB 제약 위반은 409 CONFLICT이고 저장하려던 값은 응답에 나가지 않는다")
    void dataIntegrityViolation() throws Exception {
        mockMvc.perform(get("/api/_probe/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(content().string(not(containsString("someone@example.com"))));
    }

    @Test
    @DisplayName("읽은 뒤 다른 요청이 먼저 지우거나 바꾼 행을 고치면 500이 아니라 409 CONFLICT")
    void staleRow() throws Exception {
        mockMvc.perform(get("/api/_probe/stale"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    @DisplayName("예상하지 못한 예외는 500 INTERNAL_ERROR이고 예외 메시지는 응답에 나가지 않는다")
    void unexpectedException() throws Exception {
        mockMvc.perform(get("/api/_probe/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("secret-detail"))));
    }
}
