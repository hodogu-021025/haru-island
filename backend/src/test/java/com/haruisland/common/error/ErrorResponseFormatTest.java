package com.haruisland.common.error;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.Role;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class ErrorResponseFormatTest {

    private static final String UTC_TIMESTAMP = "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,6})?Z$";

    @Autowired
    MockMvc mockMvc;

    @Test
    @WithAuthUser
    @DisplayName("로그인한 요청의 없는 경로는 우리 에러 형식의 404다")
    void unknownPathIsNotFoundForAuthenticatedUser() throws Exception {
        mockMvc.perform(get("/api/not-exists"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").value(matchesPattern(UTC_TIMESTAMP)))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @Test
    @DisplayName("로그인하지 않은 요청은 경로가 있든 없든 우리 에러 형식의 401이다")
    void anyProtectedPathIsUnauthorizedWithoutLogin() throws Exception {
        mockMvc.perform(get("/api/not-exists"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCESS_TOKEN_INVALID"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").value(matchesPattern(UTC_TIMESTAMP)));
    }

    @Test
    @WithAuthUser(role = Role.USER)
    @DisplayName("관리자가 아닌 사람의 관리자 API 호출은 우리 에러 형식의 403이다")
    void adminPathIsForbiddenForUser() throws Exception {
        mockMvc.perform(get("/api/admin/anything"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("모든 응답에 요청 ID 헤더가 붙는다")
    void responseHasRequestId() throws Exception {
        mockMvc.perform(get("/api/not-exists")).andExpect(header().exists("X-Request-Id"));
    }

    @Test
    @WithAuthUser
    @DisplayName("local이 아닌 프로필에서는 API 문서 화면이 꺼져 있다")
    void apiDocsAreDisabledOutsideLocal() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound());
    }
}
