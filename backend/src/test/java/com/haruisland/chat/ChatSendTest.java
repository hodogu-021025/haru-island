package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.haruisland.chat.domain.ChatEventType;
import com.haruisland.chat.dto.ChatMessageEvent;
import com.haruisland.chat.dto.ChatSendRequest;
import com.haruisland.chat.service.ChatMessageService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.support.IntegrationTest;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 전체 채팅 보내기를 실제 섬·회원 데이터로 확인한다 (specs/chat.md).
 *
 * <p>커밋된 뒤에만 뿌리는지 봐야 하므로 이 테스트는 트랜잭션으로 감싸지 않는다. 넣은 행은 {@code @AfterEach}에서 지운다
 * (CONVENTIONS.md 백엔드 테스트).
 *
 * <p>호출 횟수는 사용자별로 세므로 테스트마다 다른 회원을 쓴다. 회원 번호는 이 클래스 전용 대역(87xx)이다.
 */
@IntegrationTest
class ChatSendTest {

    private static final long ID_FROM = 8701;
    private static final long ID_TO = 8799;

    static final long OWNER = 8701;
    static final long SENDER = 8702;
    static final long OUTSIDER = 8703;
    static final long ROLLBACK = 8704;
    static final long FLOODER = 8705;
    static final long TRIMMER = 8706;

    @Autowired
    ChatMessageService chatMessageService;

    @Autowired
    RateLimitProperties rateLimits;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @MockitoSpyBean
    SimpMessagingTemplate messagingTemplate;

    Long islandId;
    String topic;

    @BeforeEach
    void createIsland() {
        insertUser(OWNER, "보내기섬장");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at)"
                        + " VALUES (?, '보내기 섬', now(), now()) RETURNING id",
                Long.class,
                OWNER);
        insertMember(OWNER, "OWNER");
        for (long id : List.of(SENDER, ROLLBACK, FLOODER, TRIMMER)) {
            insertUser(id, "섬원" + id);
            insertMember(id, "MEMBER");
        }
        insertUser(OUTSIDER, "보내기외부인");
        topic = "/topic/island/" + islandId + "/chat";
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM chat_messages WHERE sender_id BETWEEN ? AND ?", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM island_members WHERE user_id BETWEEN ? AND ?", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM islands WHERE owner_id BETWEEN ? AND ?", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM users WHERE id BETWEEN ? AND ?", ID_FROM, ID_TO);
    }

    @Test
    @DisplayName("보내면 저장하고, 커밋된 뒤 그 섬 채널로 명세 모양대로 뿌린다")
    void sendsAndBroadcastsAfterCommit() {
        chatMessageService.send(islandId, SENDER, new ChatSendRequest("안녕하세요"));

        assertThat(contents()).containsExactly("안녕하세요");

        ArgumentCaptor<ChatMessageEvent> captor = ArgumentCaptor.forClass(ChatMessageEvent.class);
        verify(messagingTemplate).convertAndSend(eq(topic), captor.capture());
        ChatMessageEvent sent = captor.getValue();
        assertThat(sent.type()).isEqualTo(ChatEventType.MESSAGE);
        assertThat(sent.userId()).isEqualTo(SENDER);
        assertThat(sent.nickname()).isEqualTo("섬원" + SENDER);
        assertThat(sent.content()).isEqualTo("안녕하세요");
        assertThat(sent.id()).isNotNull();
    }

    @Test
    @DisplayName("되돌려지면 저장도 하지 않고 뿌리지도 않는다")
    void noBroadcastOnRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            chatMessageService.send(islandId, ROLLBACK, new ChatSendRequest("사라질 말"));
            status.setRollbackOnly();
        });

        assertThat(contents()).isEmpty();
        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    }

    @Test
    @DisplayName("섬원이 아니면 NOT_ISLAND_MEMBER 이고 저장도 발행도 없다")
    void rejectsOutsider() {
        assertThatThrownBy(() -> chatMessageService.send(islandId, OUTSIDER, new ChatSendRequest("끼어들기")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(IslandErrorCode.NOT_ISLAND_MEMBER);

        assertThat(contents()).isEmpty();
        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    }

    @Test
    @DisplayName("한도만큼 보내고 나면 그다음은 TOO_MANY_REQUESTS 이고, 넘은 것은 저장되지 않는다")
    void rateLimited() {
        int limit = rateLimits.chat().limit();
        for (int i = 0; i < limit; i++) {
            chatMessageService.send(islandId, FLOODER, new ChatSendRequest("메시지 " + i));
        }

        assertThatThrownBy(() -> chatMessageService.send(islandId, FLOODER, new ChatSendRequest("한 번 더")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.TOO_MANY_REQUESTS);

        assertThat(contents()).hasSize(limit);
    }

    @Test
    @DisplayName("앞뒤 공백은 떼고 저장한다 (DB가 세는 글자 수와 맞춘다)")
    void trimsContent() {
        chatMessageService.send(islandId, TRIMMER, new ChatSendRequest("  안녕  "));

        assertThat(contents()).containsExactly("안녕");
    }

    /** 이 섬에 저장된 메시지 내용, 보낸 순서대로. */
    private List<String> contents() {
        return jdbcTemplate.queryForList(
                "SELECT content FROM chat_messages WHERE island_id = ? ORDER BY id", String.class, islandId);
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
}
