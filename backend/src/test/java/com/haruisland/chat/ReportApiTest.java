package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.transaction.annotation.Transactional;

/**
 * 신고 접수 API (specs/admin.md {@code POST /api/reports}).
 *
 * <p>회원 번호를 고정하지 않고 DB가 만들게 둔다. 호출 제한 횟수는 Redis에 1시간 남고 {@code @Transactional}로 롤백되지 않아, 고정
 * 번호를 쓰면 한 시간 안에 여러 번 돌릴 때 앞 실행의 횟수가 쌓여 429로 깨진다 ({@code InquiryApiTest}와 같은 이유).
 */
@IntegrationTest
@Transactional
class ReportApiTest {

    /** 어떤 회원·메시지도 쓰지 않는 번호. 404를 만들 때 쓴다. */
    static final long MISSING = 999_999_999L;

    private static final AtomicLong NICKNAMES = new AtomicLong();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    long reporter;
    long target;
    Long islandId;

    @BeforeEach
    void createIsland() {
        reporter = insertUser();
        target = insertUser();
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                target);
        insertMember(target, "OWNER");
        insertMember(reporter, "MEMBER");
    }

    @Test
    @DisplayName("회원 신고는 201. 복사할 원문이 없다")
    void reportUser() throws Exception {
        report(reporter, "USER", target, "ABUSE", "욕을 했어요")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.targetType").value("USER"))
                .andExpect(jsonPath("$.reason").value("ABUSE"))
                .andExpect(jsonPath("$.status").value("OPEN"));

        assertThat(copiedContentOf("USER", target)).isNull();
    }

    @Test
    @DisplayName("메시지 신고는 원문을 복사해 둔다. 가린 메시지도 원문을 복사한다")
    void reportChatMessage() throws Exception {
        long messageId = insertMessage(target, "욕설입니다", true);

        report(reporter, "CHAT_MESSAGE", messageId, "ABUSE", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.targetType").value("CHAT_MESSAGE"));

        assertThat(copiedContentOf("CHAT_MESSAGE", messageId)).isEqualTo("욕설입니다");
    }

    @Test
    @DisplayName("복사한 원문은 응답에 담지 않는다 (가린 메시지가 신고자에게 되돌아가면 안 된다)")
    void copiedContentIsNotReturned() throws Exception {
        long messageId = insertMessage(target, "가려진 욕설", true);

        report(reporter, "CHAT_MESSAGE", messageId, "ABUSE", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.copiedContent").doesNotExist());
    }

    @Test
    @DisplayName("설명을 비워 보내면 null로 저장한다 (DB가 빈 문자열을 받지 않는다)")
    void blankDescriptionBecomesNull() throws Exception {
        report(reporter, "USER", target, "SPAM", "   ").andExpect(status().isCreated());

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT description FROM reports WHERE reporter_id = ?", String.class, reporter))
                .isNull();
    }

    @Test
    @DisplayName("자기 자신과 자기가 쓴 메시지는 신고할 수 없다 (400 INVALID_INPUT)")
    void cannotReportSelf() throws Exception {
        long mine = insertMessage(reporter, "내가 쓴 글", false);

        report(reporter, "USER", reporter, "ABUSE", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        report(reporter, "CHAT_MESSAGE", mine, "ABUSE", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        assertThat(countOf(reporter)).isZero();
    }

    @Test
    @DisplayName("다른 섬 메시지는 없는 메시지와 같은 404다 (그 섬 멤버만 신고할 수 있다)")
    void cannotReportOtherIslandMessage() throws Exception {
        long outsider = insertUser();
        long messageId = insertMessage(target, "남의 섬 대화", false);

        report(outsider, "CHAT_MESSAGE", messageId, "ABUSE", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertThat(countOf(outsider)).isZero();
    }

    @Test
    @DisplayName("섬을 나가면 그 섬 메시지도 신고할 수 없다 (404)")
    void cannotReportAfterLeavingIsland() throws Exception {
        long messageId = insertMessage(target, "있을 때 오간 말", false);
        jdbcTemplate.update("DELETE FROM island_members WHERE island_id = ? AND user_id = ?", islandId, reporter);

        report(reporter, "CHAT_MESSAGE", messageId, "ABUSE", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("없는 회원·메시지를 신고하면 404 NOT_FOUND")
    void missingTarget() throws Exception {
        report(reporter, "USER", MISSING, "ABUSE", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        report(reporter, "CHAT_MESSAGE", MISSING, "ABUSE", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("같은 대상을 다시 신고하면 409 ALREADY_REPORTED")
    void duplicateReport() throws Exception {
        report(reporter, "USER", target, "ABUSE", null).andExpect(status().isCreated());

        report(reporter, "USER", target, "SPAM", "사유를 바꿔도 안 된다")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_REPORTED"));

        assertThat(countOf(reporter)).isEqualTo(1);
    }

    @Test
    @DisplayName("사유를 고르지 않으면 400 INVALID_INPUT")
    void reasonIsRequired() throws Exception {
        report(reporter, "USER", target, null, "사유 없이 보냄")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("신고는 1시간에 10건까지이고, 11번째는 429다 (specs/rate-limit.md)")
    void rateLimited() throws Exception {
        for (int i = 0; i < 10; i++) {
            report(reporter, "USER", insertUser(), "SPAM", null).andExpect(status().isCreated());
        }

        report(reporter, "USER", insertUser(), "SPAM", null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        assertThat(countOf(reporter)).isEqualTo(10);
    }

    @Test
    @DisplayName("409를 받은 시도는 시간당 횟수에 세지 않는다")
    void conflictDoesNotUseRateLimit() throws Exception {
        report(reporter, "USER", target, "ABUSE", null).andExpect(status().isCreated());
        // 같은 대상으로 한도(10)보다 많이 다시 시도한다. 모두 409다.
        for (int i = 0; i < 12; i++) {
            report(reporter, "USER", target, "ABUSE", null).andExpect(status().isConflict());
        }

        // 실제로 넣은 것은 1건뿐이라 다른 대상은 아직 넣을 수 있다.
        report(reporter, "USER", insertUser(), "SPAM", null).andExpect(status().isCreated());
    }

    private ResultActions report(long userId, String targetType, long targetId, String reason, String description)
            throws Exception {
        String body = """
                {"targetType":%s,"targetId":%d,"reason":%s,"description":%s}""".formatted(json(targetType), targetId, json(reason), json(description));
        return mockMvc.perform(post("/api/reports")
                .with(loggedInAs(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    /** JSON 문자열 값. null이면 JSON의 null로 보낸다 (칸을 비우고 보내는 경우). */
    private static String json(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private static RequestPostProcessor loggedInAs(long userId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority()))));
    }

    private long countOf(long reporterId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM reports WHERE reporter_id = ?", Long.class, reporterId);
    }

    private String copiedContentOf(String targetType, long targetId) {
        return jdbcTemplate.queryForObject(
                "SELECT copied_content FROM reports WHERE target_type = ? AND target_id = ?",
                String.class,
                targetType,
                targetId);
    }

    private long insertUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "신고" + NICKNAMES.incrementAndGet());
    }

    private void insertMember(long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at)"
                        + " VALUES (?, ?, ?, now(), now())",
                islandId,
                userId,
                role);
    }

    private long insertMessage(long senderId, String content, boolean blinded) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO chat_messages (island_id, sender_id, content, blinded, sent_at)"
                        + " VALUES (?, ?, ?, ?, now()) RETURNING id",
                Long.class,
                islandId,
                senderId,
                content,
                blinded);
    }
}
