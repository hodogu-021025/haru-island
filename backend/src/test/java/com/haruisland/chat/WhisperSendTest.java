package com.haruisland.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.haruisland.chat.dto.WhisperEvent;
import com.haruisland.chat.dto.WhisperSendRequest;
import com.haruisland.chat.service.BannedWordFilter;
import com.haruisland.chat.service.WhisperService;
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
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 귓속말을 실제 회원 데이터로 확인한다 (specs/chat.md).
 *
 * <p>귓속말은 <b>섬원인지를 보지 않는다.</b> 지금 그 섬에 들어가 있는지만 본다. 섬에 들어갈 때 섬원인지는 {@code IslandEnterService}가
 * 이미 확인했으므로, 들어가 있다는 것이 섬원이라는 뜻이다.
 *
 * <p>들어가 있는지는 {@link WorldFacade#isIn}이 메모리로만 답하고 실제로 들어가려면 STOMP 세션이 있어야 해서, 여기서는
 * {@code WorldFacade}를 가짜로 두고 누가 들어가 있는지만 정해 준다 ({@link ChatSendTest}와 같은 방식).
 *
 * <p>호출 횟수는 사용자별로 세고, 보낸 사람을 확인한 <b>뒤</b>에 세므로 거절되는 요청도 횟수를 먹는다. 그래서 테스트마다 다른 회원을 쓴다. 회원
 * 번호는 이 클래스 전용 대역(76xx)이다.
 */
@IntegrationTest
class WhisperSendTest {

    private static final long ID_FROM = 7601;
    private static final long ID_TO = 7699;

    static final long OWNER = 7601;
    static final long SENDER = 7602;
    /** 귓속말을 받는 사람. 받기만 해서 호출 횟수를 쓰지 않으므로 여러 테스트가 같이 쓴다. */
    static final long LISTENER = 7603;
    /** 이 섬에 들어가 있지 않다 (isIn이 false). */
    static final long ELSEWHERE = 7604;

    static final long FLOODER = 7605;
    static final long CURSER = 7606;
    static final long SELF_TALKER = 7607;
    static final long SEEKER = 7608;
    static final long PROBER = 7609;
    /** users 테이블에 아예 없는 번호. */
    static final long GHOST = 7698;

    private static final String QUEUE = "/queue/whisper";

    @Autowired
    WhisperService whisperService;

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
        insertUser(OWNER, "귓속말섬장");
        islandId = jdbcTemplate.queryForObject(
                "INSERT INTO islands (owner_id, name, created_at, updated_at)"
                        + " VALUES (?, '귓속말 섬', now(), now()) RETURNING id",
                Long.class,
                OWNER);
        // 이 섬에 들어가 있는 사람들.
        for (long id : List.of(SENDER, LISTENER, FLOODER, CURSER, SELF_TALKER, SEEKER, PROBER)) {
            insertUser(id, "섬원" + id);
            given(worldFacade.isIn(id, islandId)).willReturn(true);
        }
        // 회원이지만 들어가 있지 않다. 정하지 않은 isIn은 Mockito가 false로 답한다.
        insertUser(ELSEWHERE, "섬원" + ELSEWHERE);
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM banned_words WHERE created_by BETWEEN ? AND ?", ID_FROM, ID_TO);
        bannedWordFilter.reload();
        jdbcTemplate.update("DELETE FROM islands WHERE owner_id BETWEEN ? AND ?", ID_FROM, ID_TO);
        jdbcTemplate.update("DELETE FROM users WHERE id BETWEEN ? AND ?", ID_FROM, ID_TO);
    }

    @Test
    @DisplayName("같은 섬에 있으면 받는 사람 개인 큐로만 가고, 저장하지도 보낸 사람에게 돌려주지도 않는다")
    void sendsToListenerOnly() {
        whisperService.send(islandId, SENDER, new WhisperSendRequest(LISTENER, "  둘만 아는 말  "));

        ArgumentCaptor<WhisperEvent> captor = ArgumentCaptor.forClass(WhisperEvent.class);
        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(LISTENER)), eq(QUEUE), captor.capture());
        WhisperEvent sent = captor.getValue();
        assertThat(sent.fromUserId()).isEqualTo(SENDER);
        assertThat(sent.fromNickname()).isEqualTo("섬원" + SENDER);
        assertThat(sent.content()).isEqualTo("둘만 아는 말");
        assertThat(sent.sentAt()).isNotNull();

        // 보낸 사람에게는 돌려주지 않는다 (화면이 자기가 친 글을 그대로 띄운다).
        verify(messagingTemplate, never())
                .convertAndSendToUser(eq(String.valueOf(SENDER)), any(String.class), any(Object.class));
        // 저장하지 않는다 (specs/chat.md "저장 안 함"). 섬 채널로 새어 나가지도 않는다.
        assertThat(savedCount()).isZero();
        verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
    }

    @Test
    @DisplayName("금칙어는 가려서 보낸다")
    void masksBannedWord() {
        jdbcTemplate.update(
                "INSERT INTO banned_words (word, created_by, created_at, updated_at) VALUES (?, ?, now(), now())",
                "테스트금칙어",
                OWNER);
        bannedWordFilter.reload();

        whisperService.send(islandId, CURSER, new WhisperSendRequest(LISTENER, "이건 테스트금칙어 입니다"));

        ArgumentCaptor<WhisperEvent> captor = ArgumentCaptor.forClass(WhisperEvent.class);
        verify(messagingTemplate).convertAndSendToUser(eq(String.valueOf(LISTENER)), eq(QUEUE), captor.capture());
        assertThat(captor.getValue().content()).isEqualTo("이건 *** 입니다");
    }

    @Test
    @DisplayName("자기 자신에게는 보낼 수 없다")
    void rejectsSelf() {
        assertThatThrownBy(() -> whisperService.send(islandId, SELF_TALKER, new WhisperSendRequest(SELF_TALKER, "혼잣말")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.INVALID_INPUT);

        verifyNothingSent();
    }

    @Test
    @DisplayName("보내는 사람이 그 섬에 들어가 있지 않으면 NOT_ISLAND_MEMBER")
    void rejectsSenderNotInIsland() {
        assertThatThrownBy(() -> whisperService.send(islandId, ELSEWHERE, new WhisperSendRequest(LISTENER, "밖에서")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(IslandErrorCode.NOT_ISLAND_MEMBER);

        verifyNothingSent();
    }

    @Test
    @DisplayName("받는 사람이 그 섬에 없으면 NOT_FOUND")
    void rejectsListenerNotInIsland() {
        assertThatThrownBy(() -> whisperService.send(islandId, SEEKER, new WhisperSendRequest(ELSEWHERE, "거기 있어?")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.NOT_FOUND);

        verifyNothingSent();
    }

    @Test
    @DisplayName("없는 회원에게 보내도 같은 NOT_FOUND 다 (누가 어느 섬에 있는지 알아낼 수 없다)")
    void hidesWhetherUserExists() {
        assertThatThrownBy(() -> whisperService.send(islandId, PROBER, new WhisperSendRequest(GHOST, "누구세요")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.NOT_FOUND);

        verifyNothingSent();
    }

    @Test
    @DisplayName("한도만큼 보내고 나면 그다음은 TOO_MANY_REQUESTS (전체 채팅과 같은 통을 쓴다)")
    void rateLimited() {
        int limit = rateLimits.chat().limit();
        for (int i = 0; i < limit; i++) {
            whisperService.send(islandId, FLOODER, new WhisperSendRequest(LISTENER, "메시지 " + i));
        }

        assertThatThrownBy(() -> whisperService.send(islandId, FLOODER, new WhisperSendRequest(LISTENER, "한 번 더")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.TOO_MANY_REQUESTS);

        verify(messagingTemplate, times(limit))
                .convertAndSendToUser(eq(String.valueOf(LISTENER)), eq(QUEUE), any(Object.class));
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
