package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.haruisland.chat.dto.ChatSendRequest;
import com.haruisland.chat.dto.LocalChatEvent;
import com.haruisland.chat.service.BannedWordFilter;
import com.haruisland.chat.service.LocalChatService;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.ratelimit.RateLimitProperties;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.support.IntegrationTest;
import com.haruisland.world.WorldFacade;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 근접 말풍선을 실제 회원 데이터로 확인한다 (specs/chat.md "근접 말풍선은 서버가 대상을 고릅니다").
 *
 * <p>누가 가까이 있는지는 {@link WorldFacade#nearbyUsers}가 서버 메모리의 위치로 답하고, 위치를 넣으려면 STOMP 세션이 있어야 한다. 그래서
 * 여기서는 {@code WorldFacade}를 가짜로 두고 "누가 가까이 있는지"만 정해 준다 ({@link WhisperSendTest}와 같은 방식). 거리를 재는 쪽은
 * world의 {@code IslandPresenceNearbyTest}가 확인한다.
 *
 * <p>호출 횟수는 사용자별로 세므로 테스트마다 다른 회원이 보낸다. 회원 번호는 이 클래스 전용 대역(75xx)이다.
 */
@IntegrationTest
class LocalChatSendTest {

    private static final long ID_FROM = 7501;
    private static final long ID_TO = 7599;

    static final long OWNER = 7501;
    static final long SPEAKER = 7502;
    /** 가까이 있는 두 사람. 받기만 해서 호출 횟수를 쓰지 않으므로 여러 테스트가 같이 쓴다. */
    static final long NEAR_A = 7503;

    static final long NEAR_B = 7504;
    /** 같은 섬에 있지만 멀리 있다 (nearbyUsers가 돌려주지 않는다). */
    static final long FAR = 7505;
    /** 이 섬에 들어가 있지 않다 (isIn이 false). */
    static final long ELSEWHERE = 7506;

    static final long FLOODER = 7507;
    static final long CURSER = 7508;
    /** 가까이에 아무도 없다. */
    static final long LONER = 7509;
    /** 받는 사람 중 한 명에게 보내기가 실패한다. */
    static final long UNLUCKY = 7510;

    private static final String QUEUE = "/queue/chat/local";

    @Autowired
    LocalChatService localChatService;

    @Autowired
    BannedWordFilter bannedWordFilter;

    @Autowired
    RateLimitProperties rateLimits;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SimpMessagingTemplate messagingTemplate;

    @MockitoBean
    WorldFacade worldFacade;

    Long islandId;

    @BeforeEach
    void createIsland() {
        insertUser(OWNER, "말풍선섬장");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at)"
                        + " VALUES (?, '말풍선 섬', now(), now()) RETURNING id",
                Long.class,
                OWNER);
        // 이 섬에 들어가 있는 사람들.
        for (long id : List.of(SPEAKER, NEAR_A, NEAR_B, FAR, FLOODER, CURSER, LONER, UNLUCKY)) {
            insertUser(id, "섬원" + id);
            given(worldFacade.isIn(id, islandId)).willReturn(true);
        }
        // 회원이지만 들어가 있지 않다. 정하지 않은 isIn은 Mockito가 false로 답한다.
        insertUser(ELSEWHERE, "섬원" + ELSEWHERE);

        // 누가 가까이 있는지. FAR는 어디에도 넣지 않는다. LONER는 정하지 않아 Mockito가 빈 목록으로 답한다.
        given(worldFacade.nearbyUsers(SPEAKER, islandId)).willReturn(List.of(NEAR_A, NEAR_B));
        given(worldFacade.nearbyUsers(UNLUCKY, islandId)).willReturn(List.of(NEAR_A, NEAR_B));
        given(worldFacade.nearbyUsers(FLOODER, islandId)).willReturn(List.of(NEAR_A));
        given(worldFacade.nearbyUsers(CURSER, islandId)).willReturn(List.of(NEAR_A));
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM banned_words WHERE created_by BETWEEN ? AND ?", ID_FROM, ID_TO);
        bannedWordFilter.reload();
        jdbcTemplate.update("DELETE FROM islands WHERE owner_id BETWEEN ? AND ?", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM users WHERE id BETWEEN ? AND ?", ID_FROM, ID_TO);
    }

    @Test
    @DisplayName("가까이 있는 사람 각자의 개인 큐로만 가고, 멀리 있는 사람·보낸 사람에게는 안 가며 저장하지도 않는다")
    void sendsToNearbyOnly() {
        localChatService.send(islandId, SPEAKER, new ChatSendRequest("  거기 누구 있어요?  "));

        ArgumentCaptor<LocalChatEvent> captor = ArgumentCaptor.forClass(LocalChatEvent.class);
        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(NEAR_A)), eq(QUEUE), captor.capture());
        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(NEAR_B)), eq(QUEUE), any(Object.class));
        LocalChatEvent sent = captor.getValue();
        assertThat(sent.fromUserId()).isEqualTo(SPEAKER);
        assertThat(sent.fromNickname()).isEqualTo("섬원" + SPEAKER);
        assertThat(sent.content()).isEqualTo("거기 누구 있어요?");
        assertThat(sent.sentAt()).isNotNull();

        // 같은 섬이어도 멀리 있으면 받지 않는다. 보낸 사람에게도 돌려주지 않는다 (화면이 자기 글을 띄운다).
        verify(messagingTemplate, never())
                .convertAndSendToUser(eq(String.valueOf(FAR)), any(String.class), any(Object.class));
        verify(messagingTemplate, never())
                .convertAndSendToUser(eq(String.valueOf(SPEAKER)), any(String.class), any(Object.class));
        // 섬 채널로는 나가지 않는다. 나가면 화면에서 걸러도 모두가 받는다 (specs/chat.md).
        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
        assertThat(savedCount()).isZero();
    }

    @Test
    @DisplayName("금칙어는 가려서 보낸다")
    void masksBannedWord() {
        jdbcTemplate.update(
                "INSERT INTO banned_words (word, created_by, created_at, updated_at) VALUES (?, ?, now(), now())",
                "테스트금칙어",
                OWNER);
        bannedWordFilter.reload();

        localChatService.send(islandId, CURSER, new ChatSendRequest("이건 테스트금칙어 입니다"));

        ArgumentCaptor<LocalChatEvent> captor = ArgumentCaptor.forClass(LocalChatEvent.class);
        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(NEAR_A)), eq(QUEUE), captor.capture());
        assertThat(captor.getValue().content()).isEqualTo("이건 *** 입니다");
    }

    @Test
    @DisplayName("가까이에 아무도 없으면 오류 없이 끝나고 아무에게도 보내지 않는다")
    void noOneNearby() {
        assertThatCode(() -> localChatService.send(islandId, LONER, new ChatSendRequest("혼잣말")))
                .doesNotThrowAnyException();

        verifyNothingSent();
    }

    @Test
    @DisplayName("보내는 사람이 그 섬에 들어가 있지 않으면 NOT_ISLAND_MEMBER 이고, 누가 가까이 있는지 찾지도 않는다")
    void rejectsSenderNotInIsland() {
        assertThatThrownBy(() -> localChatService.send(islandId, ELSEWHERE, new ChatSendRequest("밖에서")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(IslandErrorCode.NOT_ISLAND_MEMBER);

        verify(worldFacade, never()).nearbyUsers(anyLong(), anyLong());
        verifyNothingSent();
    }

    @Test
    @DisplayName("한도만큼 보내고 나면 그다음은 TOO_MANY_REQUESTS 이고, 넘긴 요청은 받을 사람을 찾지도 않는다")
    void rateLimited() {
        int limit = rateLimits.chat().limit();
        for (int i = 0; i < limit; i++) {
            localChatService.send(islandId, FLOODER, new ChatSendRequest("메시지 " + i));
        }

        assertThatThrownBy(() -> localChatService.send(islandId, FLOODER, new ChatSendRequest("한 번 더")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.TOO_MANY_REQUESTS);

        // 한도는 보낸 사람을 확인한 바로 뒤에 센다. 넘긴 요청이 nearbyUsers까지 가지 않았는지 횟수로 본다.
        verify(worldFacade, times(limit)).nearbyUsers(FLOODER, islandId);
        verify(messagingTemplate, times(limit))
                .convertAndSendToUser(eq(String.valueOf(NEAR_A)), eq(QUEUE), any(Object.class));
    }

    @Test
    @DisplayName("한 사람에게 보내기가 실패해도 나머지에게는 보낸다")
    void keepsSendingWhenOneFails() {
        doThrow(new MessagingException("끊긴 연결"))
                .when(messagingTemplate)
                .convertAndSendToUser(eq(String.valueOf(NEAR_A)), eq(QUEUE), any(Object.class));

        assertThatCode(() -> localChatService.send(islandId, UNLUCKY, new ChatSendRequest("들려요?")))
                .doesNotThrowAnyException();

        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(NEAR_B)), eq(QUEUE), any(Object.class));
    }

    private void verifyNothingSent() {
        verify(messagingTemplate, never())
                .convertAndSendToUser(any(String.class), any(String.class), any(Object.class));
    }

    private int savedCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM chat_messages WHERE island_id = ?", Integer.class, islandId);
        return count == null ? 0 : count;
    }

    private void insertUser(long id, String nickname) {
        jdbcTemplate.update(
                "INSERT INTO users (id, nickname, role, status, created_at, updated_at) OVERRIDING SYSTEM VALUE"
                        + " VALUES (?, ?, 'USER', 'ACTIVE', now(), now())",
                id,
                nickname);
    }
}
