package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.WithAuthUser;
import com.haruisland.support.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * 채팅 기록 조회 API를 실제 섬·회원 데이터로 확인한다 (섬 멤버 확인도 진짜 IslandFacade를 탄다).
 *
 * <p>회원 번호는 이 클래스 전용 대역(86xx)을 쓴다 (CONVENTIONS.md 백엔드 테스트).
 */
@IntegrationTest
@Transactional
class ChatMessageApiTest {

    static final long OWNER = 8601;
    static final long MEMBER = 8602;
    static final long OUTSIDER = 8603;
    static final long WITHDRAWN = 8604;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    Long islandId;
    String base;

    @BeforeEach
    void createIsland() {
        insertUser(OWNER, "섬장");
        insertUser(MEMBER, "섬원");
        insertUser(OUTSIDER, "외부인");
        insertUser(WITHDRAWN, "탈퇴예정");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '섬장의 섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                OWNER);
        insertMember(islandId, OWNER, "OWNER");
        insertMember(islandId, MEMBER, "MEMBER");
        base = "/api/islands/" + islandId + "/chat-messages";
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("섬원이 조회하면 오래된 메시지가 앞에, 최신이 뒤에 온다")
    void listOldestFirst() throws Exception {
        insertMessage(MEMBER, "첫 번째", false);
        insertMessage(OWNER, "두 번째", false);
        insertMessage(MEMBER, "세 번째", false);

        list().andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].content").value("첫 번째"))
                .andExpect(jsonPath("$.items[2].content").value("세 번째"));
    }

    @Test
    @WithAuthUser(userId = OUTSIDER)
    @DisplayName("섬원이 아니면 403 NOT_ISLAND_MEMBER")
    void outsiderIsRejected() throws Exception {
        list().andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("NOT_ISLAND_MEMBER"));
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("가린 메시지는 원문 대신 안내 문구를 주지만, DB에는 원문이 남는다")
    void blindedMessage() throws Exception {
        long id = insertMessage(OWNER, "욕설", true);

        list().andExpect(jsonPath("$.items[0].blinded").value(true))
                .andExpect(jsonPath("$.items[0].content").value("관리자가 가린 메시지입니다"));

        assertThat(jdbcTemplate.queryForObject("SELECT content FROM chat_messages WHERE id = ?", String.class, id))
                .isEqualTo("욕설");
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("before를 주면 그 메시지보다 앞의 것만, 그 메시지 자신은 빼고 온다")
    void listBefore() throws Exception {
        insertMessage(MEMBER, "첫 번째", false);
        insertMessage(MEMBER, "두 번째", false);
        long third = insertMessage(MEMBER, "세 번째", false);

        list("before", String.valueOf(third))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].content").value("첫 번째"))
                .andExpect(jsonPath("$.items[1].content").value("두 번째"));
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("보낸 사람이 탈퇴했으면 '탈퇴한 사용자'로 보이고, 메시지는 남는다")
    void withdrawnSenderName() throws Exception {
        insertMessage(WITHDRAWN, "안녕하세요", false);
        jdbcTemplate.update(
                "UPDATE users SET nickname = NULL, status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", WITHDRAWN);

        list().andExpect(jsonPath("$.items[0].senderName").value("탈퇴한 사용자"))
                .andExpect(jsonPath("$.items[0].content").value("안녕하세요"));
    }

    @Test
    @WithAuthUser(userId = MEMBER)
    @DisplayName("size가 1~50 밖이면 400 INVALID_INPUT")
    void sizeOutOfRange() throws Exception {
        list("size", "51")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        list("size", "0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    private ResultActions list(String... params) throws Exception {
        MockHttpServletRequestBuilder request = get(base);
        for (int i = 0; i < params.length; i += 2) {
            request = request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request);
    }

    /** 한 테스트 안에서 로그인한 사람을 바꿔 가며 요청한다 (@WithAuthUser는 테스트 하나에 한 사람). */
    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        var auth = new UsernamePasswordAuthenticationToken(new AuthUser(userId, Role.USER), null, List.of());
        return mockMvc.perform(request.with(authentication(auth)));
    }

    private void insertUser(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
    }

    private void insertMember(long island, long userId, String role) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at)"
                        + " VALUES (?, ?, ?, now(), now())",
                island,
                userId,
                role);
    }

    /** 채팅은 STOMP로만 보낼 수 있어서(아직 없음) SQL로 직접 넣는다. 돌려주는 id로 before를 만든다. */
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
