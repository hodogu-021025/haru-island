package com.haruisland.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.admin.domain.InquiryStatus;
import com.haruisland.admin.service.AdminInquiryService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/** 관리자 문의 처리: 목록, 상세, 답변, 처리 상태 바꾸기 (specs/admin.md "문의"). 테스트마다 롤백한다. */
@IntegrationTest
@Transactional
class AdminInquiryApiTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    AdminInquiryService adminInquiryService;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    EntityManager entityManager;

    @Test
    @DisplayName("목록은 최근 것부터 주고, 상태로 거르며, 쓴 회원 이름을 붙이고, before·size로 쪽을 넘긴다")
    void list() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long withdrawnId = insertWithdrawnUser();
        long first = insertInquiry(userId, "첫 문의", "OPEN");
        long second = insertAnswered(userId, "둘째 문의", adminId);
        long third = insertInquiry(withdrawnId, "탈퇴한 회원의 문의", "OPEN");
        long fourth = insertInquiry(userId, "닫은 문의", "CLOSED");

        String page = admin(get("/api/admin/inquiries").param("size", "3"), adminId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains((int) fourth, (int) third, (int) second)))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.items[1].authorId").value(withdrawnId))
                .andExpect(jsonPath("$.items[1].authorName").value("탈퇴한 사용자"))
                .andExpect(jsonPath("$.items[2].status").value("ANSWERED"))
                .andExpect(jsonPath("$.items[2].answeredAt").isString())
                // 내용과 답변은 상세에서만 준다
                .andExpect(jsonPath("$.items[0].content").doesNotExist())
                .andExpect(jsonPath("$.items[2].answer").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(JsonPath.<String>read(page, "$.items[0].authorName")).startsWith("관리문의");

        admin(
                        get("/api/admin/inquiries")
                                .param("before", String.valueOf(second))
                                .param("size", "3"),
                        adminId)
                .andExpect(jsonPath("$.items[*].id", contains((int) first)))
                .andExpect(jsonPath("$.hasMore").value(false));

        admin(get("/api/admin/inquiries").param("status", "OPEN").param("size", "1"), adminId)
                .andExpect(jsonPath("$.items[*].id", contains((int) third)))
                .andExpect(jsonPath("$.hasMore").value(true));
        admin(get("/api/admin/inquiries").param("status", "OPEN").param("before", String.valueOf(third)), adminId)
                .andExpect(jsonPath("$.items[*].id", contains((int) first)));

        admin(get("/api/admin/inquiries").param("status", "WAITING"), adminId).andExpect(status().isBadRequest());
        admin(get("/api/admin/inquiries").param("size", "101"), adminId).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("상세는 내용·답변과 쓴 회원·답변한 관리자를 주고, 없는 문의는 404다")
    void detail() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long id = insertAnswered(userId, "결제 문의", adminId);

        admin(get("/api/admin/inquiries/{id}", id), adminId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("결제 문의"))
                .andExpect(jsonPath("$.content").value("내용"))
                .andExpect(jsonPath("$.authorId").value(userId))
                .andExpect(jsonPath("$.answer").value("확인했습니다"))
                .andExpect(jsonPath("$.answeredById").value(adminId))
                .andExpect(jsonPath("$.answeredByName").isString());

        admin(get("/api/admin/inquiries/{id}", Long.MAX_VALUE), adminId).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("답변하면 ANSWERED가 되고, 사용자가 답변을 보며, 조치 이력에 제목과 함께 남는다")
    void answer() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long id = insertInquiry(userId, "환불 문의", "OPEN");

        answer(id, adminId, "  확인 후\n환불했습니다 \n")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.answer").value("확인 후\n환불했습니다"))
                .andExpect(jsonPath("$.answeredById").value(adminId))
                .andExpect(jsonPath("$.answeredAt").isString());

        mockMvc.perform(get("/api/inquiries/{id}", id).with(loggedInAs(userId, Role.USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.answer").value("확인 후\n환불했습니다"))
                // 사용자에게는 답변한 관리자를 보여 주지 않는다
                .andExpect(jsonPath("$.answeredById").doesNotExist());
        assertThat(actionsOf(id)).containsExactly("INQUIRY_ANSWER:" + adminId + ":환불 문의");
    }

    @Test
    @DisplayName("이미 답변한 문의는 덮어쓰지 않고 409, 답변 없이 닫은 문의는 답하면 다시 열린다")
    void answerRules() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long answered = insertAnswered(userId, "답한 문의", adminId);
        long closed = insertInquiry(userId, "닫은 문의", "CLOSED");

        answer(answered, adminId, "다시 쓴 답변")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(jdbcTemplate.queryForObject("SELECT answer FROM inquiries WHERE id = ?", String.class, answered))
                .isEqualTo("확인했습니다");
        assertThat(actionsOf(answered)).isEmpty();

        answer(closed, adminId, "늦었지만 답변드립니다")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWERED"));

        answer(Long.MAX_VALUE, adminId, "답변").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("답변은 1~2000자, 공백만 있거나 NUL이 있으면 400이고 한국어 문구가 나온다")
    void answerValidation() throws Exception {
        long adminId = insertUser("ADMIN");
        long id = insertInquiry(insertUser("USER"), "문의", "OPEN");

        answer(id, adminId, "  ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("answer"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("답변은 1~2000자로 입력해 주세요"));
        answer(id, adminId, "가".repeat(2001)).andExpect(status().isBadRequest());
        answer(id, adminId, "답변\u0000").andExpect(status().isBadRequest());
        answer(id, adminId, null).andExpect(status().isBadRequest());

        answer(id, adminId, "가".repeat(2000)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("닫기와 다시 열기: 답변이 없으면 OPEN, 있으면 ANSWERED로만 다시 열고, 이력에 바뀐 상태를 남긴다")
    void changeStatus() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long open = insertInquiry(userId, "스팸", "OPEN");
        long answered = insertAnswered(userId, "답한 문의", adminId);

        changeStatus(open, adminId, "CLOSED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        changeStatus(open, adminId, "ANSWERED")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        changeStatus(open, adminId, "OPEN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));
        assertThat(actionsOf(open))
                .containsExactly(
                        "INQUIRY_STATUS_CHANGE:" + adminId + ":OPEN → CLOSED",
                        "INQUIRY_STATUS_CHANGE:" + adminId + ":CLOSED → OPEN");

        changeStatus(answered, adminId, "OPEN").andExpect(status().isConflict());
        changeStatus(answered, adminId, "CLOSED").andExpect(status().isOk());
        changeStatus(answered, adminId, "OPEN").andExpect(status().isConflict());
        changeStatus(answered, adminId, "ANSWERED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("확인했습니다"));
    }

    @Test
    @DisplayName("닫을 때 남긴 사유는 관리자 상세와 이력에 남고, 다시 열거나 답하면 지워지며, 회원에게는 보이지 않는다")
    void closeReason() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long id = insertInquiry(userId, "광고 글", "OPEN");

        changeStatus(id, adminId, "CLOSED", "  광고 글이라 닫음  ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closeReason").value("광고 글이라 닫음"));
        admin(get("/api/admin/inquiries/{id}", id), adminId)
                .andExpect(jsonPath("$.closeReason").value("광고 글이라 닫음"));
        mockMvc.perform(get("/api/inquiries/{id}", id).with(loggedInAs(userId, Role.USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closeReason").doesNotExist());

        // 롤백하는 테스트라 직접 내보내서 DB CHECK(종료 사유는 닫힌 문의에만)를 거치게 한다.
        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject("SELECT close_reason FROM inquiries WHERE id = ?", String.class, id))
                .isEqualTo("광고 글이라 닫음");

        // 이미 닫힌 문의를 또 닫으면 아무것도 하지 않으므로 사유도 그대로다.
        changeStatus(id, adminId, "CLOSED", "다른 사유")
                .andExpect(jsonPath("$.closeReason").value("광고 글이라 닫음"));

        changeStatus(id, adminId, "OPEN", "다시 여는 사유")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closeReason").doesNotExist());
        assertThat(actionsOf(id))
                .containsExactly(
                        "INQUIRY_STATUS_CHANGE:" + adminId + ":OPEN → CLOSED: 광고 글이라 닫음",
                        "INQUIRY_STATUS_CHANGE:" + adminId + ":CLOSED → OPEN");

        changeStatus(id, adminId, "CLOSED", "답변 없이 닫음").andExpect(status().isOk());
        answer(id, adminId, "늦었지만 답변드립니다")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.closeReason").doesNotExist());
        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject("SELECT close_reason FROM inquiries WHERE id = ?", String.class, id))
                .isNull();
    }

    @Test
    @DisplayName("종료 사유는 비워도 되지만, 쓰면 한 줄 1~200자이고 공백만 있으면 400이다")
    void closeReasonValidation() throws Exception {
        long adminId = insertUser("ADMIN");
        long id = insertInquiry(insertUser("USER"), "문의", "OPEN");

        changeStatus(id, adminId, "CLOSED", "   ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("closeReason"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("종료 사유는 한 줄로 1~200자까지 입력해 주세요"));
        changeStatus(id, adminId, "CLOSED", "가".repeat(201)).andExpect(status().isBadRequest());
        changeStatus(id, adminId, "CLOSED", "첫 줄\n둘째 줄").andExpect(status().isBadRequest());
        assertThat(actionsOf(id)).isEmpty();

        changeStatus(id, adminId, "CLOSED", "가".repeat(200))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closeReason").value("가".repeat(200)));
        changeStatus(id, adminId, "OPEN").andExpect(status().isOk());
        changeStatus(id, adminId, "CLOSED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closeReason").doesNotExist());
    }

    @Test
    @DisplayName("같은 상태로 바꾸면 아무것도 하지 않고 이력도 남기지 않으며, 상태를 빼거나 없는 문의면 400·404다")
    void changeStatusEdges() throws Exception {
        long adminId = insertUser("ADMIN");
        long id = insertInquiry(insertUser("USER"), "문의", "OPEN");

        changeStatus(id, adminId, "OPEN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));
        assertThat(actionsOf(id)).isEmpty();

        changeStatus(id, adminId, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].message").value("처리 상태를 골라 주세요"));
        changeStatus(Long.MAX_VALUE, adminId, "CLOSED").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("관리자가 아니면 403, 로그인하지 않으면 401")
    void requiresAdmin() throws Exception {
        long userId = insertUser("USER");
        long id = insertInquiry(userId, "문의", "OPEN");

        mockMvc.perform(get("/api/admin/inquiries").with(loggedInAs(userId, Role.USER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/inquiries/{id}/answer", id)
                        .with(loggedInAs(userId, Role.USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\":\"셀프 답변\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/inquiries")).andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("다른 관리자가 답변하는 중에 답하면, 그 답변이 끝난 뒤 이미 답변한 문의로 보고 409다 (나중 답변이 덮어쓰지 않는다)")
    void answerWhileAnsweringConflicts() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long id = insertInquiry(userId, "문의", "OPEN");
        try {
            String outcome = whileOtherAdminAnswers(id, adminId, () -> {
                try {
                    adminInquiryService.answer(adminId, id, "나중 답변");
                    return "OK";
                } catch (BusinessException e) {
                    return e.getErrorCode().code();
                }
            });

            assertThat(outcome).isEqualTo("CONFLICT");
            assertThat(jdbcTemplate.queryForObject("SELECT answer FROM inquiries WHERE id = ?", String.class, id))
                    .isEqualTo("먼저 한 답변");
        } finally {
            cleanUp(adminId, userId);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("다른 관리자가 답변하는 중에 닫으면, 답변을 지우지 않고 답변한 채로 닫는다")
    void closeWhileAnsweringKeepsAnswer() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long id = insertInquiry(userId, "문의", "OPEN");
        try {
            String outcome = whileOtherAdminAnswers(id, adminId, () -> {
                adminInquiryService.changeStatus(adminId, id, InquiryStatus.CLOSED, null);
                return "OK";
            });

            assertThat(outcome).isEqualTo("OK");
            assertThat(jdbcTemplate.queryForMap("SELECT status, answer FROM inquiries WHERE id = ?", id))
                    .containsEntry("status", "CLOSED")
                    .containsEntry("answer", "먼저 한 답변");
        } finally {
            cleanUp(adminId, userId);
        }
    }

    /**
     * 다른 관리자가 문의 행을 잠근 채 답변하는 동안 {@code action}을 부른다. {@code action}이 잠금을 기다리기 시작한 것을 확인한 뒤 답변을
     * 커밋하므로, 잠금이 없으면 {@code action}은 답변 전의 행을 읽는다.
     */
    private String whileOtherAdminAnswers(long inquiryId, long adminId, Callable<String> action) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch locked = new CountDownLatch(1);
            CountDownLatch actionWaiting = new CountDownLatch(1);
            Future<?> answering = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                jdbcTemplate.queryForObject("SELECT id FROM inquiries WHERE id = ? FOR UPDATE", Long.class, inquiryId);
                locked.countDown();
                await(actionWaiting);
                jdbcTemplate.update(
                        "UPDATE inquiries SET status = 'ANSWERED', answer = '먼저 한 답변', answered_by = ?,"
                                + " answered_at = now() WHERE id = ?",
                        adminId,
                        inquiryId);
            }));
            await(locked);

            Future<String> result = executor.submit(action);
            waitUntilSomeoneWaitsForInquiryLock();
            actionWaiting.countDown();
            answering.get(10, TimeUnit.SECONDS);
            return result.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    /** 문의 행을 잠그려고 기다리는 요청이 생길 때까지 기다린다 (다른 세션의 잠금 대기와 헷갈리지 않게 문의 조회만 센다). */
    private void waitUntilSomeoneWaitsForInquiryLock() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                                + " AND query ILIKE '%from inquiries%'",
                        Integer.class)
                == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("요청이 문의 행 잠금을 기다리지 않았다");
            }
            Thread.sleep(20);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("기다리는 시간이 지났다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    // 동시 요청 테스트는 실제로 커밋하므로 넣은 행을 직접 지운다.
    private void cleanUp(long adminId, long userId) {
        jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", adminId);
        jdbcTemplate.update("DELETE FROM inquiries WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?)", adminId, userId);
    }

    private ResultActions admin(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, long adminId)
            throws Exception {
        return mockMvc.perform(request.with(loggedInAs(adminId, Role.ADMIN)));
    }

    private ResultActions answer(long inquiryId, long adminId, String answer) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("answer", answer);
        return mockMvc.perform(post("/api/admin/inquiries/{id}/answer", inquiryId)
                .with(loggedInAs(adminId, Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions changeStatus(long inquiryId, long adminId, String status) throws Exception {
        return changeStatus(inquiryId, adminId, status, null);
    }

    private ResultActions changeStatus(long inquiryId, long adminId, String status, String closeReason)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("status", status);
        if (closeReason != null) {
            body.put("closeReason", closeReason);
        }
        return mockMvc.perform(patch("/api/admin/inquiries/{id}", inquiryId)
                .with(loggedInAs(adminId, Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private static RequestPostProcessor loggedInAs(long userId, Role role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, role), null, List.of(new SimpleGrantedAuthority(role.authority()))));
    }

    private long insertUser(String role) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "관리문의" + NICKNAMES.incrementAndGet(),
                role);
    }

    private long insertWithdrawnUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, withdrawn_at, created_at, updated_at)"
                        + " VALUES (NULL, 'USER', 'WITHDRAWN', now(), now(), now()) RETURNING id",
                Long.class);
    }

    private long insertInquiry(long userId, String title, String status) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO inquiries (user_id, category, title, content, status, created_at, updated_at)"
                        + " VALUES (?, 'ETC', ?, '내용', ?, now(), now()) RETURNING id",
                Long.class,
                userId,
                title,
                status);
    }

    private long insertAnswered(long userId, String title, long adminId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO inquiries (user_id, category, title, content, status, answer, answered_by, answered_at,"
                        + " created_at, updated_at)"
                        + " VALUES (?, 'ETC', ?, '내용', 'ANSWERED', '확인했습니다', ?, now(), now(), now()) RETURNING id",
                Long.class,
                userId,
                title,
                adminId);
    }

    /** 이 문의에 남은 조치를 "종류:관리자:사유"로. */
    private List<String> actionsOf(long inquiryId) {
        return jdbcTemplate.queryForList(
                "SELECT action_type || ':' || admin_id || ':' || reason FROM admin_actions"
                        + " WHERE target_type = 'INQUIRY' AND target_id = ? ORDER BY id",
                String.class,
                inquiryId);
    }
}
