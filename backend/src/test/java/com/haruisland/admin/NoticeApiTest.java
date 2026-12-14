package com.haruisland.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.admin.dto.NoticeRequest;
import com.haruisland.admin.service.NoticeService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/** 공지: 사용자 목록·상세, 관리자 쓰기·고치기·지우기 (specs/admin.md "공지사항"). 테스트마다 롤백한다. */
@IntegrationTest
@Transactional
class NoticeApiTest {

    private static final AtomicInteger NICKNAMES = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    NoticeService noticeService;

    @Autowired
    EntityManager entityManager;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Test
    @DisplayName("관리자가 공지를 쓰면 앞뒤 공백을 빼고 저장하고, 조치 이력에 제목과 함께 남긴다")
    void create() throws Exception {
        long adminId = insertUser("ADMIN");

        long id = idOf(send(post("/api/admin/notices"), adminId, Role.ADMIN, "  점검 안내  ", "\n 오늘 밤\n점검합니다 \n", true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("점검 안내"))
                .andExpect(jsonPath("$.content").value("오늘 밤\n점검합니다"))
                .andExpect(jsonPath("$.pinned").value(true))
                .andExpect(jsonPath("$.createdAt").isString())
                .andExpect(jsonPath("$.updatedAt").isString())
                .andExpect(jsonPath("$.createdBy").doesNotExist()));

        assertThat(jdbcTemplate.queryForMap("SELECT title, pinned, created_by FROM notices WHERE id = ?", id))
                .containsEntry("title", "점검 안내")
                .containsEntry("pinned", true)
                .containsEntry("created_by", adminId);
        assertThat(actionsOf(id)).containsExactly("NOTICE_CREATE:" + adminId + ":점검 안내");
    }

    @Test
    @DisplayName("목록 첫 쪽은 고정 공지 전부와 나머지를 최근 것부터 주고, 다음 쪽은 고정 공지 없이 before로 넘긴다. 지운 공지는 빠진다")
    void lists() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long first = insertNotice(adminId, "첫 공지", false);
        long pinnedOld = insertNotice(adminId, "고정 1", true);
        long second = insertNotice(adminId, "둘째 공지", false);
        long deleted = insertNotice(adminId, "지운 공지", false);
        jdbcTemplate.update("UPDATE notices SET deleted_at = now(), deleted_by = ? WHERE id = ?", adminId, deleted);
        long pinnedNew = insertNotice(adminId, "고정 2", true);
        long third = insertNotice(adminId, "셋째 공지", false);

        String page = mockMvc.perform(
                        get("/api/notices").with(loggedInAs(userId, Role.USER)).param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pinned.length()").value(2))
                .andExpect(jsonPath("$.pinned[0].id").value(pinnedNew))
                .andExpect(jsonPath("$.pinned[1].id").value(pinnedOld))
                .andExpect(jsonPath("$.pinned[0].pinned").value(true))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(third))
                .andExpect(jsonPath("$.items[1].id").value(second))
                .andExpect(jsonPath("$.items[1].title").value("둘째 공지"))
                .andExpect(jsonPath("$.items[1].createdAt").isString())
                .andExpect(jsonPath("$.items[1].content").doesNotExist())
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        long lastId = JsonPath.<Number>read(page, "$.items[1].id").longValue();

        mockMvc.perform(get("/api/notices")
                        .with(loggedInAs(userId, Role.USER))
                        .param("size", "2")
                        .param("before", String.valueOf(lastId)))
                .andExpect(jsonPath("$.pinned.length()").value(0))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first))
                .andExpect(jsonPath("$.hasMore").value(false));

        mockMvc.perform(get("/api/notices").with(loggedInAs(userId, Role.USER)).param("size", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("상세는 내용까지 주고 쓴 관리자는 주지 않는다. 지운 공지와 없는 공지는 404")
    void gets() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long id = insertNotice(adminId, "공지", false);
        long deleted = insertNotice(adminId, "지운 공지", false);
        jdbcTemplate.update("UPDATE notices SET deleted_at = now(), deleted_by = ? WHERE id = ?", adminId, deleted);

        mockMvc.perform(get("/api/notices/{id}", id).with(loggedInAs(userId, Role.USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("공지"))
                .andExpect(jsonPath("$.content").value("내용"))
                .andExpect(jsonPath("$.pinned").value(false))
                .andExpect(jsonPath("$.createdBy").doesNotExist());
        mockMvc.perform(get("/api/notices/{id}", deleted).with(loggedInAs(userId, Role.USER)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(get("/api/notices/{id}", Long.MAX_VALUE).with(loggedInAs(userId, Role.USER)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("고치면 세 값을 모두 덮어쓰고 조치 이력에 남긴다. 지운 공지·없는 공지는 404")
    void updates() throws Exception {
        long adminId = insertUser("ADMIN");
        long id = insertNotice(adminId, "옛 제목", true);
        long deleted = insertNotice(adminId, "지운 공지", false);
        jdbcTemplate.update("UPDATE notices SET deleted_at = now(), deleted_by = ? WHERE id = ?", adminId, deleted);

        send(put("/api/admin/notices/{id}", id), adminId, Role.ADMIN, " 새 제목 ", "새 내용", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.title").value("새 제목"))
                .andExpect(jsonPath("$.content").value("새 내용"))
                .andExpect(jsonPath("$.pinned").value(false));

        assertThat(jdbcTemplate.queryForMap("SELECT title, content, pinned FROM notices WHERE id = ?", id))
                .containsEntry("title", "새 제목")
                .containsEntry("content", "새 내용")
                .containsEntry("pinned", false);
        // 제목이 바뀌면 이전 제목도 남긴다 (고친 뒤 지워도 무엇이었는지 남게).
        assertThat(actionsOf(id)).containsExactly("NOTICE_UPDATE:" + adminId + ":옛 제목 → 새 제목");

        send(put("/api/admin/notices/{id}", deleted), adminId, Role.ADMIN, "제목", "내용", false)
                .andExpect(status().isNotFound());
        send(put("/api/admin/notices/{id}", Long.MAX_VALUE), adminId, Role.ADMIN, "제목", "내용", false)
                .andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT deleted_at IS NOT NULL FROM notices WHERE id = ?", Boolean.class, deleted))
                .isTrue();
    }

    @Test
    @DisplayName("지우면 행을 남기고 지운 표시와 고정 풀기를 하고 조치 이력에 남긴다. 다시 지우면 404")
    void deletes() throws Exception {
        long adminId = insertUser("ADMIN");
        long id = insertNotice(adminId, "고정 공지", true);

        mockMvc.perform(delete("/api/admin/notices/{id}", id).with(loggedInAs(adminId, Role.ADMIN)))
                .andExpect(status().isNoContent());
        // 테스트는 한 트랜잭션이라 지운 표시가 아직 DB에 쓰이지 않았다. SQL로 확인하기 전에 쓴다.
        entityManager.flush();

        assertThat(jdbcTemplate.queryForMap(
                        "SELECT title, pinned, deleted_by, deleted_at FROM notices WHERE id = ?", id))
                .containsEntry("title", "고정 공지")
                .containsEntry("pinned", false)
                .containsEntry("deleted_by", adminId)
                .extractingByKey("deleted_at")
                .isNotNull();
        assertThat(actionsOf(id)).containsExactly("NOTICE_DELETE:" + adminId + ":고정 공지");

        mockMvc.perform(delete("/api/admin/notices/{id}", id).with(loggedInAs(adminId, Role.ADMIN)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/admin/notices/{id}", Long.MAX_VALUE).with(loggedInAs(adminId, Role.ADMIN)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("고정은 3개까지다. 넘으면 쓰기·고치기 모두 409이고, 이미 고정된 공지는 고정한 채로 고칠 수 있고, 하나를 지우면 다시 고정할 수 있다")
    void limitsPinned() throws Exception {
        long adminId = insertUser("ADMIN");
        long pinned = insertNotice(adminId, "고정 1", true);
        insertNotice(adminId, "고정 2", true);
        insertNotice(adminId, "고정 3", true);
        long plain = insertNotice(adminId, "보통", false);

        send(post("/api/admin/notices"), adminId, Role.ADMIN, "고정 4", "내용", true)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOO_MANY_PINNED_NOTICES"));
        send(put("/api/admin/notices/{id}", plain), adminId, Role.ADMIN, "보통", "내용", true)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOO_MANY_PINNED_NOTICES"));
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "고정 안 함", "내용", false)
                .andExpect(status().isCreated());
        send(put("/api/admin/notices/{id}", pinned), adminId, Role.ADMIN, "고정 1 고침", "내용", true)
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/admin/notices/{id}", pinned).with(loggedInAs(adminId, Role.ADMIN)))
                .andExpect(status().isNoContent());
        send(put("/api/admin/notices/{id}", plain), adminId, Role.ADMIN, "보통", "내용", true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pinned").value(true));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notices WHERE pinned", Integer.class))
                .isEqualTo(3);
    }

    @Test
    @DisplayName("제목은 한 줄 1~100자, 내용은 1~5000자, 제어 문자와 보이지 않는 글자만 있는 글은 안 되고 고정 여부는 꼭 보낸다")
    void validatesInput() throws Exception {
        long adminId = insertUser("ADMIN");

        send(post("/api/admin/notices"), adminId, Role.ADMIN, "가".repeat(100), "나".repeat(5000), false)
                .andExpect(status().isCreated());
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "가".repeat(101), "내용", false)
                .andExpect(status().isBadRequest());
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "제목", "나".repeat(5001), false)
                .andExpect(status().isBadRequest());
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "  ", "내용", false).andExpect(status().isBadRequest());
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "첫 줄\n둘째 줄", "내용", false)
                .andExpect(status().isBadRequest());
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "제목", "내용\u0000", false)
                .andExpect(status().isBadRequest());
        // 줄·문단 구분 문자(U+2028, U+2029)도 제목에서는 줄바꿈으로 본다
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "첫 줄\u2028둘째 줄", "내용", false)
                .andExpect(status().isBadRequest());
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "첫 줄\u2029둘째 줄", "내용", false)
                .andExpect(status().isBadRequest());
        // 보이지 않는 글자(줄바꿈 없는 공백, 폭 없는 공백, BOM, 한글 채움 문자)로만 된 글은 빈 글로 본다. 글자 사이에 섞인 것은 받는다
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "\u00A0\u200B", "내용", false)
                .andExpect(status().isBadRequest());
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "제목", "\u3164\n\uFEFF", false)
                .andExpect(status().isBadRequest());
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "공지\u00A0안내", "내용", false)
                .andExpect(status().isCreated());
        send(post("/api/admin/notices"), adminId, Role.ADMIN, "제목", "내용", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("pinned"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("고정 여부를 골라 주세요"));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notices", Integer.class))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("관리자가 아니면 쓰기·고치기·지우기는 403, 로그인하지 않으면 보기도 401")
    void requiresRoles() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUser("USER");
        long id = insertNotice(adminId, "공지", false);

        send(post("/api/admin/notices"), userId, Role.USER, "제목", "내용", false).andExpect(status().isForbidden());
        send(put("/api/admin/notices/{id}", id), userId, Role.USER, "제목", "내용", false)
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/notices/{id}", id).with(loggedInAs(userId, Role.USER)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/notices")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notices/{id}", id)).andExpect(status().isUnauthorized());
        assertThat(jdbcTemplate.queryForObject("SELECT title FROM notices WHERE id = ?", String.class, id))
                .isEqualTo("공지");
    }

    @Test
    @DisplayName("DB 제약: 지운 시각과 지운 관리자는 함께 있고, 지운 공지는 고정되어 있지 않다")
    void constraints() {
        long adminId = insertUser("ADMIN");
        long id = insertNotice(adminId, "공지", true);

        assertViolates(
                "ck_notices_deleted_not_pinned",
                "UPDATE notices SET deleted_at = now(), deleted_by = ? WHERE id = ?",
                adminId,
                id);
        assertViolates("ck_notices_deleted", "UPDATE notices SET pinned = false, deleted_at = now() WHERE id = ?", id);
        assertViolates("ck_notices_title", "UPDATE notices SET title = ' 제목' WHERE id = ?", id);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("고정 공지가 2개일 때 두 관리자가 동시에 고정 공지를 써도 하나만 고정된다")
    void concurrentPinKeepsLimit() throws Exception {
        long adminId = insertUser("ADMIN");
        List<Long> created = new ArrayList<>();
        created.add(insertNotice(adminId, "고정 1", true));
        created.add(insertNotice(adminId, "고정 2", true));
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
                        noticeService.create(adminId, new NoticeRequest("동시에", "내용", true));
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

            assertThat(outcomes).containsExactlyInAnyOrder("OK", "TOO_MANY_PINNED_NOTICES");
            assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM notices WHERE pinned", Integer.class))
                    .isEqualTo(3);
        } finally {
            executor.shutdownNow();
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", adminId);
            jdbcTemplate.update("DELETE FROM notices WHERE created_by = ?", adminId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", adminId);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("다른 관리자가 지우는 중에 고치면, 지우기가 끝난 뒤 지운 공지로 보고 404다 (지운 공지를 되살리지 않는다)")
    void updateWhileDeletingDoesNotRestore() throws Exception {
        long adminId = insertUser("ADMIN");
        long id = insertNotice(adminId, "공지", false);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch locked = new CountDownLatch(1);
            CountDownLatch updateWaiting = new CountDownLatch(1);
            // 지우는 쪽: 행을 잠근 채, 고치는 쪽이 기다리기 시작한 뒤에 지운 표시를 하고 커밋한다.
            Future<?> deleting = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                jdbcTemplate.queryForObject("SELECT id FROM notices WHERE id = ? FOR UPDATE", Long.class, id);
                locked.countDown();
                await(updateWaiting);
                jdbcTemplate.update("UPDATE notices SET deleted_at = now(), deleted_by = ? WHERE id = ?", adminId, id);
            }));
            await(locked);

            Future<String> updating = executor.submit(() -> {
                try {
                    noticeService.update(adminId, id, new NoticeRequest("고친 제목", "고친 내용", false));
                    return "OK";
                } catch (BusinessException e) {
                    return e.getErrorCode().code();
                }
            });
            waitUntilSomeoneWaitsForLock();
            updateWaiting.countDown();
            deleting.get(10, TimeUnit.SECONDS);

            assertThat(updating.get(10, TimeUnit.SECONDS)).isEqualTo("NOT_FOUND");
            assertThat(jdbcTemplate.queryForMap("SELECT title, deleted_at FROM notices WHERE id = ?", id))
                    .containsEntry("title", "공지")
                    .extractingByKey("deleted_at")
                    .isNotNull();
        } finally {
            executor.shutdownNow();
            jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", adminId);
            jdbcTemplate.update("DELETE FROM notices WHERE created_by = ?", adminId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", adminId);
        }
    }

    private void waitUntilSomeoneWaitsForLock() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (jdbcTemplate.queryForObject(
                        // 공지 행을 잠그려고 기다리는 요청만 센다 (다른 세션의 잠금 대기와 헷갈리지 않게).
                        "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                                + " AND query ILIKE '%from notices%'",
                        Integer.class)
                == 0) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("고치는 요청이 행 잠금을 기다리지 않았다");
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

    private ResultActions send(
            MockHttpServletRequestBuilder request, long userId, Role role, String title, String content, Boolean pinned)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("title", title);
        body.put("content", content);
        body.put("pinned", pinned);
        return mockMvc.perform(request.with(loggedInAs(userId, role))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private static long idOf(ResultActions result) throws Exception {
        return JsonPath.<Number>read(result.andReturn().getResponse().getContentAsString(), "$.id")
                .longValue();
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
                "공지" + NICKNAMES.incrementAndGet(),
                role);
    }

    private long insertNotice(long adminId, String title, boolean pinned) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO notices (title, content, pinned, created_by, created_at, updated_at)"
                        + " VALUES (?, '내용', ?, ?, now(), now()) RETURNING id",
                Long.class,
                title,
                pinned,
                adminId);
    }

    /** 이 공지에 남은 조치를 "종류:관리자:사유"로. */
    private List<String> actionsOf(long noticeId) {
        return jdbcTemplate.queryForList(
                "SELECT action_type || ':' || admin_id || ':' || reason FROM admin_actions"
                        + " WHERE target_type = 'NOTICE' AND target_id = ? ORDER BY id",
                String.class,
                noticeId);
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
}
