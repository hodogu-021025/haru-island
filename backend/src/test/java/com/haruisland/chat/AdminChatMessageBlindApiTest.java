package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.chat.domain.ChatEventType;
import com.haruisland.chat.dto.ChatBlindedEvent;
import com.haruisland.chat.service.ChatMessageBlindService;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * 관리자 메시지 가리기 (specs/admin.md {@code POST /api/admin/chat-messages/{id}/blind}).
 *
 * <p>커밋된 뒤에만 섬에 알리는지 봐야 하므로 이 테스트는 트랜잭션으로 감싸지 않는다. 넣은 행은 {@code @AfterEach}에서 지운다 (CONVENTIONS.md 백엔드
 * 테스트). 섬에 알렸는지는 {@code SimpMessagingTemplate}을 감시해서 본다.
 */
@IntegrationTest
class AdminChatMessageBlindApiTest {

    private static final AtomicLong NICKNAMES = new AtomicLong();

    private static final String CONTENT = "가릴 말";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    ChatMessageBlindService chatMessageBlindService;

    @MockitoSpyBean
    SimpMessagingTemplate messagingTemplate;

    /** 이 테스트가 만든 회원. 끝나면 이 회원들이 남긴 것을 모두 지운다. */
    final List<Long> users = new ArrayList<>();

    long admin;
    long sender;
    long messageId;
    String topic;

    @BeforeEach
    void createMessage() {
        admin = insertUser("ADMIN");
        sender = insertUser("USER");
        long islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at) VALUES (?, '가리기 섬', now(), now())"
                        + " RETURNING id",
                Long.class,
                sender);
        messageId = jdbcTemplate.queryForObject(
                "INSERT INTO chat_messages (island_id, sender_id, content, blinded, sent_at)"
                        + " VALUES (?, ?, ?, false, now()) RETURNING id",
                Long.class,
                islandId,
                sender,
                CONTENT);
        topic = "/topic/island/" + islandId + "/chat";
    }

    @AfterEach
    void cleanUp() {
        for (long userId : users) {
            jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", userId);
            jdbcTemplate.update("DELETE FROM chat_messages WHERE sender_id = ?", userId);
            jdbcTemplate.update("DELETE FROM islands WHERE owner_id = ?", userId);
        }
        for (long userId : users) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @DisplayName("가리면 blinded만 바뀌고 원문은 남는다. 이력을 남기고, 커밋된 뒤 그 섬 채널로 명세 모양대로 알린다")
    void blinds() throws Exception {
        blind(admin, Role.ADMIN, messageId).andExpect(status().isNoContent());

        assertThat(isBlinded()).isTrue();
        // 원문은 지우지 않는다. 신고를 처리하는 근거다.
        assertThat(content()).isEqualTo(CONTENT);
        // 사유는 남기지 않는다. 조치 이력에는 채팅 원문을 넣지 않는다.
        assertThat(actions()).containsExactly("MESSAGE_BLIND:" + admin + ":사유 없음");

        ArgumentCaptor<ChatBlindedEvent> captor = ArgumentCaptor.forClass(ChatBlindedEvent.class);
        verify(messagingTemplate).convertAndSend(eq(topic), captor.capture());
        ChatBlindedEvent sent = captor.getValue();
        assertThat(sent.type()).isEqualTo(ChatEventType.BLINDED);
        assertThat(sent.messageId()).isEqualTo(messageId);
        // specs/admin.md: { "type": "BLINDED", "messageId": 99 }
        assertThat(objectMapper.writeValueAsString(sent))
                .isEqualTo("{\"type\":\"BLINDED\",\"messageId\":" + messageId + "}");
    }

    @Test
    @DisplayName("이미 가린 메시지를 또 가려도 204 이고, 이력과 알림은 한 번뿐이다")
    void blindingTwiceDoesNothingMore() throws Exception {
        blind(admin, Role.ADMIN, messageId).andExpect(status().isNoContent());
        blind(admin, Role.ADMIN, messageId).andExpect(status().isNoContent());

        assertThat(isBlinded()).isTrue();
        assertThat(actions()).hasSize(1);
        verify(messagingTemplate, times(1)).convertAndSend(eq(topic), any(Object.class));
    }

    @Test
    @DisplayName("없는 메시지면 404 NOT_FOUND 이고 알리지 않는다")
    void notFound() throws Exception {
        blind(admin, Role.ADMIN, 9_000_000_000L)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    }

    @Test
    @DisplayName("관리자가 아니면 403 이고 가려지지 않는다")
    void onlyAdmin() throws Exception {
        blind(sender, Role.USER, messageId).andExpect(status().isForbidden());

        assertThat(isBlinded()).isFalse();
        assertThat(actions()).isEmpty();
        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    }

    @Test
    @DisplayName("되돌려지면 가려지지도 않고 알리지도 않는다")
    void noBroadcastOnRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            chatMessageBlindService.blind(admin, messageId);
            status.setRollbackOnly();
        });

        assertThat(isBlinded()).isFalse();
        assertThat(actions()).isEmpty();
        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    }

    @Test
    @DisplayName("두 관리자가 동시에 같은 메시지를 가려도 이력과 알림은 한 번뿐이다")
    void concurrentBlindRecordsOnce() throws Exception {
        long otherAdmin = insertUser("ADMIN");
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> results = new ArrayList<>();
            for (long adminId : List.of(admin, otherAdmin)) {
                Callable<String> blind = () -> {
                    ready.countDown();
                    start.await();
                    chatMessageBlindService.blind(adminId, messageId);
                    return "OK";
                };
                results.add(executor.submit(blind));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            for (Future<String> result : results) {
                assertThat(result.get(10, TimeUnit.SECONDS)).isEqualTo("OK");
            }

            // 뒤의 요청은 행이 풀리기를 기다렸다가 이미 가려진 것을 읽고 아무 일도 하지 않는다.
            assertThat(isBlinded()).isTrue();
            assertThat(actions()).hasSize(1);
            verify(messagingTemplate, times(1)).convertAndSend(eq(topic), any(Object.class));
        } finally {
            executor.shutdownNow();
        }
    }

    private boolean isBlinded() {
        return jdbcTemplate.queryForObject("SELECT blinded FROM chat_messages WHERE id = ?", Boolean.class, messageId);
    }

    private String content() {
        return jdbcTemplate.queryForObject("SELECT content FROM chat_messages WHERE id = ?", String.class, messageId);
    }

    /** 이 메시지에 남은 조치를 "종류:관리자:사유"로. */
    private List<String> actions() {
        return jdbcTemplate.queryForList(
                "SELECT action_type || ':' || admin_id || ':' || coalesce(reason, '사유 없음') FROM admin_actions"
                        + " WHERE target_type = 'CHAT_MESSAGE' AND target_id = ? ORDER BY id",
                String.class,
                messageId);
    }

    private ResultActions blind(long userId, Role role, long id) throws Exception {
        return mockMvc.perform(post("/api/admin/chat-messages/{id}/blind", id).with(loggedInAs(userId, role)));
    }

    private static RequestPostProcessor loggedInAs(long userId, Role role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, role), null, List.of(new SimpleGrantedAuthority(role.authority()))));
    }

    private long insertUser(String role) {
        long id = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "가리기담당" + NICKNAMES.incrementAndGet(),
                role);
        users.add(id);
        return id;
    }
}
