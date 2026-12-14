package com.haruisland.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.admin.domain.InquiryCategory;
import com.haruisland.admin.dto.CreateInquiryRequest;
import com.haruisland.admin.service.InquiryService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** 사용자 쪽 문의: 쓰기, 내 목록, 내 상세 (specs/admin.md "문의"). 테스트마다 롤백한다. */
@IntegrationTest
@Transactional
class InquiryApiTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    InquiryService inquiryService;

    @Test
    @DisplayName("문의를 쓰면 앞뒤 공백을 빼고 OPEN으로 저장하고 201로 돌려준다")
    void create() throws Exception {
        long userId = insertUser();

        write(userId, "PAYMENT", "  충전이 안 돼요  ", "\n  결제는 됐는데\n조개가 안 들어왔어요  \n")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.category").value("PAYMENT"))
                .andExpect(jsonPath("$.title").value("충전이 안 돼요"))
                .andExpect(jsonPath("$.content").value("결제는 됐는데\n조개가 안 들어왔어요"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.answer").doesNotExist())
                .andExpect(jsonPath("$.answeredAt").doesNotExist())
                .andExpect(jsonPath("$.createdAt").isString());

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT user_id, title, content, status FROM inquiries WHERE user_id = ?", userId);
        assertThat(row)
                .containsEntry("title", "충전이 안 돼요")
                .containsEntry("content", "결제는 됐는데\n조개가 안 들어왔어요")
                .containsEntry("status", "OPEN");
    }

    @Test
    @DisplayName("문의 등록 응답을 받지 못해 다시 요청해도 한 건만 저장한다")
    void retriesInquiryWithSameRequestId() throws Exception {
        long userId = insertUser();
        var payload = Map.of(
                "category", "BUG", "title", "문의", "content", "내용", "requestId", "5810f4cc-adf0-4956-8fa8-4a98f82bda36");
        String body = objectMapper.writeValueAsString(payload);

        String first = mockMvc.perform(post("/api/inquiries")
                        .with(loggedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        mockMvc.perform(post("/api/inquiries")
                        .with(loggedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id")
                        .value(JsonPath.<Number>read(first, "$.id").longValue()));
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM inquiries WHERE user_id = ?", Integer.class, userId))
                .isEqualTo(1);

        mockMvc.perform(post("/api/inquiries")
                        .with(loggedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("내용", "다른 내용")))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("제목은 한 줄 1~100자, 내용은 1~2000자다. 공백만 있거나 유형이 없거나 모르는 유형이면 400")
    void validatesInput() throws Exception {
        long userId = insertUser();

        write(userId, "BUG", "가".repeat(100), "나".repeat(2000)).andExpect(status().isCreated());
        // 이모지도 한 글자로 센다
        write(userId, "BUG", "🐚".repeat(100), "내용").andExpect(status().isCreated());

        write(userId, "BUG", "가".repeat(101), "내용").andExpect(status().isBadRequest());
        write(userId, "BUG", "제목", "나".repeat(2001)).andExpect(status().isBadRequest());
        write(userId, "BUG", "   ", "내용").andExpect(status().isBadRequest());
        write(userId, "BUG", "제목", " \n ").andExpect(status().isBadRequest());
        write(userId, "BUG", "첫 줄\n둘째 줄", "내용").andExpect(status().isBadRequest());
        // DB가 받지 않는 NUL과 화면을 깨는 제어 문자는 막는다. 내용의 줄바꿈·탭은 된다
        write(userId, "BUG", "제목", "내용\u0000").andExpect(status().isBadRequest());
        write(userId, "BUG", "제목\u0007", "내용").andExpect(status().isBadRequest());
        write(userId, "BUG", "제목\t탭", "내용").andExpect(status().isBadRequest());
        write(userId, "BUG", "탭과 줄바꿈", "첫 줄\n\t둘째 줄\r\n셋째 줄").andExpect(status().isCreated());
        // 줄·문단 구분 문자(U+2028, U+2029)도 제목에서는 줄바꿈으로 본다
        write(userId, "BUG", "첫 줄\u2028둘째 줄", "내용").andExpect(status().isBadRequest());
        write(userId, "BUG", "첫 줄\u2029둘째 줄", "내용").andExpect(status().isBadRequest());
        write(userId, null, "제목", "내용")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("category"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("문의 유형을 골라 주세요"));
        mockMvc.perform(post("/api/inquiries")
                        .with(loggedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"REFUND\",\"title\":\"제목\",\"content\":\"내용\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(post("/api/inquiries")
                        .with(loggedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"BUG\",\"content\":\"내용\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        assertThat(countOf(userId)).isEqualTo(3);
    }

    @Test
    @DisplayName("내 목록은 내 문의만 최근 것부터 주고, 내용·답변은 빼며, before·size로 쪽을 넘긴다")
    void listsMine() throws Exception {
        long userId = insertUser();
        long otherId = insertUser();
        long first = insertInquiry(userId, "첫 문의", "OPEN");
        long second = insertAnswered(userId, "둘째 문의");
        long third = insertInquiry(userId, "셋째 문의", "CLOSED");
        insertInquiry(otherId, "남의 문의", "OPEN");

        String page = mockMvc.perform(
                        get("/api/inquiries/me").with(loggedInAs(userId)).param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.items[0].id").value(third))
                .andExpect(jsonPath("$.items[0].status").value("CLOSED"))
                .andExpect(jsonPath("$.items[1].id").value(second))
                .andExpect(jsonPath("$.items[1].title").value("둘째 문의"))
                .andExpect(jsonPath("$.items[1].status").value("ANSWERED"))
                .andExpect(jsonPath("$.items[1].answeredAt").isString())
                .andExpect(jsonPath("$.items[1].content").doesNotExist())
                .andExpect(jsonPath("$.items[1].answer").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long lastId = JsonPath.<Number>read(page, "$.items[1].id").longValue();

        mockMvc.perform(get("/api/inquiries/me")
                        .with(loggedInAs(userId))
                        .param("size", "2")
                        .param("before", String.valueOf(lastId)))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first))
                .andExpect(jsonPath("$.hasMore").value(false));

        mockMvc.perform(get("/api/inquiries/me").with(loggedInAs(userId)).param("size", "0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/inquiries/me").with(loggedInAs(userId)).param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("상세는 내용과 답변까지 주고, 답변한 관리자는 주지 않는다. 남의 문의나 없는 문의는 404")
    void getsMine() throws Exception {
        long userId = insertUser();
        long otherId = insertUser();
        long mine = insertAnswered(userId, "내 문의");
        long others = insertInquiry(otherId, "남의 문의", "OPEN");

        mockMvc.perform(get("/api/inquiries/{id}", mine).with(loggedInAs(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("내 문의"))
                .andExpect(jsonPath("$.content").value("내용"))
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.answer").value("확인했습니다"))
                .andExpect(jsonPath("$.answeredAt").isString())
                .andExpect(jsonPath("$.answeredBy").doesNotExist());

        mockMvc.perform(get("/api/inquiries/{id}", others).with(loggedInAs(userId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(get("/api/inquiries/{id}", Long.MAX_VALUE).with(loggedInAs(userId)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("답변을 기다리는 문의가 5개면 409 TOO_MANY_OPEN_INQUIRIES, 하나가 답변되면 다시 쓸 수 있다")
    void limitsOpenInquiries() throws Exception {
        long userId = insertUser();
        for (int i = 0; i < 5; i++) {
            write(userId, "ETC", "문의 " + i, "내용").andExpect(status().isCreated());
        }

        write(userId, "ETC", "여섯째", "내용")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOO_MANY_OPEN_INQUIRIES"));

        jdbcTemplate.update(
                "UPDATE inquiries SET status = 'CLOSED' WHERE id = (SELECT min(id) FROM inquiries WHERE user_id = ?)",
                userId);
        write(userId, "ETC", "여섯째", "내용").andExpect(status().isCreated());
        assertThat(countOf(userId)).isEqualTo(6);
    }

    @Test
    @DisplayName("문의 쓰기는 1시간에 10건까지이고, 11번째는 429다")
    void rateLimited() throws Exception {
        long userId = insertUser();
        for (int i = 0; i < 10; i++) {
            write(userId, "ETC", "문의 " + i, "내용").andExpect(status().isCreated());
            // 답변을 기다리는 문의 수 제한에 먼저 걸리지 않게 닫아 둔다
            jdbcTemplate.update("UPDATE inquiries SET status = 'CLOSED' WHERE user_id = ?", userId);
        }

        write(userId, "ETC", "열한째", "내용")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        assertThat(countOf(userId)).isEqualTo(10);
    }

    @Test
    @DisplayName("열린 문의가 꽉 차 409를 받은 시도는 시간당 횟수에 세지 않는다")
    void conflictDoesNotUseRateLimit() throws Exception {
        long userId = insertUser();
        for (int i = 0; i < 5; i++) {
            write(userId, "ETC", "문의 " + i, "내용").andExpect(status().isCreated());
        }
        // 꽉 찬 상태로 시간당 한도(10)보다 많이 다시 시도한다.
        for (int i = 0; i < 10; i++) {
            write(userId, "ETC", "다시 시도 " + i, "내용").andExpect(status().isConflict());
        }

        // 하나가 닫히면 바로 쓸 수 있다 (실제로 쓴 것은 5건뿐이라 429가 아님).
        jdbcTemplate.update(
                "UPDATE inquiries SET status = 'CLOSED' WHERE id = (SELECT min(id) FROM inquiries WHERE user_id = ?)",
                userId);
        write(userId, "ETC", "여섯째", "내용").andExpect(status().isCreated());
        assertThat(countOf(userId)).isEqualTo(6);
    }

    @Test
    @DisplayName("로그인하지 않으면 쓰기·목록·상세 모두 401")
    void requiresLogin() throws Exception {
        mockMvc.perform(post("/api/inquiries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"ETC\",\"title\":\"제목\",\"content\":\"내용\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/inquiries/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/inquiries/1")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("DB 제약: OPEN에는 답변이 없고, ANSWERED에는 답변이 있고, 답변·답변 관리자·답변 시각은 함께 있다")
    void constraints() {
        long userId = insertUser();

        assertViolates(
                "ck_inquiries_status_answer",
                "INSERT INTO inquiries (user_id, category, title, content, status, created_at, updated_at)"
                        + " VALUES (?, 'ETC', '제목', '내용', 'ANSWERED', now(), now())",
                userId);
        assertViolates(
                "ck_inquiries_status_answer",
                "INSERT INTO inquiries (user_id, category, title, content, status, answer, answered_by,"
                        + " answered_at, created_at, updated_at)"
                        + " VALUES (?, 'ETC', '제목', '내용', 'OPEN', '답변', ?, now(), now(), now())",
                userId,
                userId);
        assertViolates(
                "ck_inquiries_answer_fields",
                "INSERT INTO inquiries (user_id, category, title, content, status, answer, created_at, updated_at)"
                        + " VALUES (?, 'ETC', '제목', '내용', 'CLOSED', '답변', now(), now())",
                userId);
        assertViolates(
                "ck_inquiries_title",
                "INSERT INTO inquiries (user_id, category, title, content, status, created_at, updated_at)"
                        + " VALUES (?, 'ETC', ' 제목', '내용', 'OPEN', now(), now())",
                userId);
    }

    /** 제약 위반 뒤에도 같은 테스트 트랜잭션에서 계속 확인할 수 있게, 세이브포인트로 그 문장만 되돌린다. */
    private void assertViolates(String constraint, String sql, Object... args) {
        jdbcTemplate.execute("SAVEPOINT before_check");
        try {
            assertThatThrownBy(() -> jdbcTemplate.update(sql, args))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining(constraint);
        } finally {
            jdbcTemplate.execute("ROLLBACK TO SAVEPOINT before_check");
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("답변을 기다리는 문의가 4개일 때 두 요청이 동시에 와도 하나만 저장된다")
    void concurrentCreateKeepsOpenLimit() throws Exception {
        long userId = insertUser();
        for (int i = 0; i < 4; i++) {
            insertInquiry(userId, "문의 " + i, "OPEN");
        }
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                Callable<String> create = () -> {
                    ready.countDown();
                    start.await();
                    try {
                        inquiryService.create(userId, new CreateInquiryRequest(InquiryCategory.ETC, "동시에", "내용", null));
                        return "OK";
                    } catch (BusinessException e) {
                        return e.getErrorCode().code();
                    }
                };
                results.add(executor.submit(create));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get(10, TimeUnit.SECONDS));
            }

            assertThat(outcomes).containsExactlyInAnyOrder("OK", "TOO_MANY_OPEN_INQUIRIES");
            assertThat(countOf(userId)).isEqualTo(5);
        } finally {
            executor.shutdownNow();
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM inquiries WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("열린 문의가 4개일 때 같은 요청을 동시에 보내도 한 건만 추가되고 한도가 찬 뒤에도 재시도할 수 있다")
    void concurrentRetryReturnsSameInquiryAtOpenLimit() throws Exception {
        long userId = insertUser();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 4; i++) {
                insertInquiry(userId, "문의 " + i, "OPEN");
            }
            var request = new CreateInquiryRequest(InquiryCategory.BUG, "동시에", "내용", UUID.randomUUID());
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            Callable<Long> create = () -> {
                ready.countDown();
                start.await();
                return inquiryService.create(userId, request).id();
            };
            Future<Long> first = executor.submit(create);
            Future<Long> second = executor.submit(create);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            Long id = first.get(10, TimeUnit.SECONDS);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(id);
            assertThat(countOf(userId)).isEqualTo(5);
            assertThat(inquiryService.create(userId, request).id()).isEqualTo(id);
            assertThat(countOf(userId)).isEqualTo(5);
        } finally {
            executor.shutdownNow();
            jdbcTemplate.update("DELETE FROM inquiries WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    private ResultActions write(long userId, String category, String title, String content) throws Exception {
        Map<String, String> body = new java.util.HashMap<>();
        body.put("category", category);
        body.put("title", title);
        body.put("content", content);
        return mockMvc.perform(post("/api/inquiries")
                .with(loggedInAs(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private static RequestPostProcessor loggedInAs(long userId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority()))));
    }

    private long insertUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "문의" + NICKNAMES.incrementAndGet());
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

    /** 관리자 답변 API가 생기기 전이라 답변된 문의는 SQL로 넣는다. 답변 관리자는 작성자 자신으로 둔다. */
    private long insertAnswered(long userId, String title) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO inquiries (user_id, category, title, content, status, answer, answered_by, answered_at,"
                        + " created_at, updated_at)"
                        + " VALUES (?, 'ETC', ?, '내용', 'ANSWERED', '확인했습니다', ?, now(), now(), now()) RETURNING id",
                Long.class,
                userId,
                title,
                userId);
    }

    private int countOf(long userId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM inquiries WHERE user_id = ?", Integer.class, userId);
    }
}
