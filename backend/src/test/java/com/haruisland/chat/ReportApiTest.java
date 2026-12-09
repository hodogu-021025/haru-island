package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * 신고 접수 API (specs/admin.md {@code POST /api/reports}).
 *
 * <p>회원 번호는 이 클래스 전용 대역(79xx)을 쓴다 (CONVENTIONS.md 백엔드 테스트).
 */
@IntegrationTest
@Transactional
class ReportApiTest {

    static final long REPORTER = 7901;
    static final long TARGET = 7902;
    static final long MISSING = 7999;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    Long islandId;

    @BeforeEach
    void createIsland() {
        insertUser(REPORTER, "신고자");
        insertUser(TARGET, "신고당하는사람");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                TARGET);
        insertMember(TARGET, "OWNER");
        insertMember(REPORTER, "MEMBER");
    }

    @Test
    @WithAuthUser(userId = REPORTER)
    @DisplayName("회원 신고는 201. 복사할 원문이 없다")
    void reportUser() throws Exception {
        report("USER", TARGET, "ABUSE", "욕을 했어요")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.targetType").value("USER"))
                .andExpect(jsonPath("$.reason").value("ABUSE"))
                .andExpect(jsonPath("$.status").value("OPEN"));

        assertThat(copiedContentOf("USER", TARGET)).isNull();
    }

    @Test
    @WithAuthUser(userId = REPORTER)
    @DisplayName("메시지 신고는 원문을 복사해 둔다. 가린 메시지도 원문을 복사한다")
    void reportChatMessage() throws Exception {
        long messageId = insertMessage(TARGET, "욕설입니다", true);

        report("CHAT_MESSAGE", messageId, "ABUSE", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.targetType").value("CHAT_MESSAGE"));

        assertThat(copiedContentOf("CHAT_MESSAGE", messageId)).isEqualTo("욕설입니다");
    }

    @Test
    @WithAuthUser(userId = REPORTER)
    @DisplayName("복사한 원문은 응답에 담지 않는다 (가린 메시지가 신고자에게 되돌아가면 안 된다)")
    void copiedContentIsNotReturned() throws Exception {
        long messageId = insertMessage(TARGET, "가려진 욕설", true);

        report("CHAT_MESSAGE", messageId, "ABUSE", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.copiedContent").doesNotExist());
    }

    @Test
    @WithAuthUser(userId = REPORTER)
    @DisplayName("설명을 비워 보내면 null로 저장한다 (DB가 빈 문자열을 받지 않는다)")
    void blankDescriptionBecomesNull() throws Exception {
        report("USER", TARGET, "SPAM", "   ").andExpect(status().isCreated());

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT description FROM reports WHERE reporter_id = ?", String.class, REPORTER))
                .isNull();
    }

    @Test
    @WithAuthUser(userId = REPORTER)
    @DisplayName("없는 회원·메시지를 신고하면 404 NOT_FOUND")
    void missingTarget() throws Exception {
        report("USER", MISSING, "ABUSE", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        report("CHAT_MESSAGE", MISSING, "ABUSE", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @WithAuthUser(userId = REPORTER)
    @DisplayName("같은 대상을 다시 신고하면 409 ALREADY_REPORTED")
    void duplicateReport() throws Exception {
        report("USER", TARGET, "ABUSE", null).andExpect(status().isCreated());

        report("USER", TARGET, "SPAM", "사유를 바꿔도 안 된다")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_REPORTED"));

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM reports WHERE reporter_id = ?", Long.class, REPORTER))
                .isEqualTo(1);
    }

    @Test
    @WithAuthUser(userId = REPORTER)
    @DisplayName("사유를 고르지 않으면 400 INVALID_INPUT")
    void reasonIsRequired() throws Exception {
        report("USER", TARGET, null, "사유 없이 보냄")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    private ResultActions report(String targetType, long targetId, String reason, String description) throws Exception {
        String body = """
                {"targetType":%s,"targetId":%d,"reason":%s,"description":%s}""".formatted(json(targetType), targetId, json(reason), json(description));
        return mockMvc.perform(
                post("/api/reports").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** JSON 문자열 값. null이면 JSON의 null로 보낸다 (칸을 비우고 보내는 경우). */
    private static String json(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private String copiedContentOf(String targetType, long targetId) {
        return jdbcTemplate.queryForObject(
                "SELECT copied_content FROM reports WHERE target_type = ? AND target_id = ?",
                String.class,
                targetType,
                targetId);
    }

    private void insertUser(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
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
