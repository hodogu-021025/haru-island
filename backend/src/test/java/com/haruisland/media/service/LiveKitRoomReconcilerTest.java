package com.haruisland.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.haruisland.common.time.AppTime;
import com.haruisland.media.client.LiveKitParticipant;
import com.haruisland.media.client.LiveKitRoom;
import com.haruisland.media.client.LiveKitRoomClient;
import com.haruisland.media.config.LiveKitProperties;
import com.haruisland.world.WorldFacade;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.ResourceAccessException;

/**
 * 섬에 없는데 LiveKit 방에 남은 사람을 내보내는지 (specs/media.md "남은 사람 정리"). LiveKit 요청은 가짜로 바꾸고, 어떤 방·참가자를 묻고 누구를 내보내는지
 * 본다. 요청 모양은 LiveKitRoomClientTest가 본다.
 */
class LiveKitRoomReconcilerTest {

    private final LiveKitRoomClient roomClient = mock(LiveKitRoomClient.class);
    private final WorldFacade worldFacade = mock(WorldFacade.class);

    /** 정리 작업이 남긴 로그. 다른 테스트의 로그 설정과 상관없이 보려고 DEBUG까지 이 목록에 모은다. */
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    private final Logger logger = (Logger) LoggerFactory.getLogger(LiveKitRoomReconciler.class);
    private Level levelBefore;

    @BeforeEach
    void captureLogs() {
        levelBefore = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        logger.detachAppender(logs);
        logger.setLevel(levelBefore);
    }

    @Test
    @DisplayName("섬 방의 참가자 중 그 섬에 없는 사람만 내보낸다")
    void removesOnlyAbsentParticipants() {
        given(roomClient.listRooms()).willReturn(List.of(new LiveKitRoom("island-9", 2)));
        given(roomClient.listParticipants("island-9"))
                .willReturn(List.of(new LiveKitParticipant("9"), new LiveKitParticipant("10")));
        given(worldFacade.isIn(9L, 9L)).willReturn(true);
        given(worldFacade.isIn(10L, 9L)).willReturn(false);

        reconciler(true).reconcile();

        verify(roomClient).removeParticipant("island-9", 10L);
        verify(roomClient, never()).removeParticipant("island-9", 9L);
    }

    @Test
    @DisplayName("다른 섬에 가 있는 사람은 앞 섬의 방에서 내보낸다 (섬 번호를 방 이름에서 읽음)")
    void judgesByRoomsIsland() {
        given(roomClient.listRooms())
                .willReturn(List.of(new LiveKitRoom("island-9", 1), new LiveKitRoom("island-10", 1)));
        given(roomClient.listParticipants("island-9")).willReturn(List.of(new LiveKitParticipant("10")));
        given(roomClient.listParticipants("island-10")).willReturn(List.of(new LiveKitParticipant("10")));
        given(worldFacade.isIn(10L, 10L)).willReturn(true);

        reconciler(true).reconcile();

        verify(roomClient).removeParticipant("island-9", 10L);
        verify(roomClient, never()).removeParticipant("island-10", 10L);
    }

    @Test
    @DisplayName("사람이 없는 방과 섬 방이 아닌 방은 참가자를 묻지 않는다")
    void skipsEmptyAndForeignRooms() {
        given(roomClient.listRooms())
                .willReturn(List.of(
                        new LiveKitRoom("island-9", 0),
                        new LiveKitRoom("island-9-zone-1", 2),
                        new LiveKitRoom("lobby", 3)));

        reconciler(true).reconcile();

        verify(roomClient, never()).listParticipants(anyString());
        verify(roomClient, never()).removeParticipant(anyString(), anyLong());
    }

    @Test
    @DisplayName("identity가 회원 번호가 아니면(우리가 만든 토큰이 아님) 건드리지 않는다")
    void skipsForeignIdentity() {
        given(roomClient.listRooms()).willReturn(List.of(new LiveKitRoom("island-9", 3)));
        given(roomClient.listParticipants("island-9"))
                .willReturn(List.of(
                        new LiveKitParticipant("EG_recorder"),
                        new LiveKitParticipant(""),
                        new LiveKitParticipant(null)));

        reconciler(true).reconcile();

        verifyNoInteractions(worldFacade);
        verify(roomClient, never()).removeParticipant(anyString(), anyLong());
    }

    @Test
    @DisplayName("방 목록을 받지 못하면 이번 차례를 건너뛰고 예외를 밖으로 던지지 않는다")
    void skipsRoundWhenListRoomsFails() {
        given(roomClient.listRooms()).willThrow(new ResourceAccessException("timeout"));

        reconciler(true).reconcile();

        verify(roomClient, never()).listParticipants(anyString());
        verifyNoInteractions(worldFacade);
    }

    @Test
    @DisplayName("한 방의 참가자를 받지 못해도 다른 방은 정리한다")
    void continuesWhenOneRoomFails() {
        given(roomClient.listRooms())
                .willReturn(List.of(new LiveKitRoom("island-4", 1), new LiveKitRoom("island-9", 1)));
        given(roomClient.listParticipants("island-4")).willThrow(new ResourceAccessException("timeout"));
        given(roomClient.listParticipants("island-9")).willReturn(List.of(new LiveKitParticipant("10")));

        reconciler(true).reconcile();

        verify(roomClient).removeParticipant("island-9", 10L);
    }

    @Test
    @DisplayName("이어서 실패하면 첫 차례만 WARN, 그 뒤는 DEBUG이고, 회복하면 INFO를 한 번 남긴다")
    void logsOnlyWhenStateChanges() {
        LiveKitRoomReconciler reconciler = reconciler(true);
        given(roomClient.listRooms())
                .willThrow(new ResourceAccessException("timeout"))
                .willThrow(new ResourceAccessException("timeout"))
                .willThrow(new ResourceAccessException("timeout"))
                .willReturn(List.of());

        for (int i = 0; i < 4; i++) {
            reconciler.reconcile();
        }

        assertThat(lines(Level.WARN))
                .containsExactly(
                        "LiveKit 방 목록을 받지 못해 이번 정리를 건너뜁니다: timeout", "LiveKit이 다시 응답할 때까지 이어지는 정리 실패는 DEBUG로만 남깁니다");
        assertThat(lines(Level.DEBUG))
                .containsExactly(
                        "LiveKit 방 목록을 받지 못해 이번 정리를 건너뜁니다: timeout", "LiveKit 방 목록을 받지 못해 이번 정리를 건너뜁니다: timeout");
        assertThat(lines(Level.INFO)).containsExactly("LiveKit이 다시 응답해 정리를 이어 갑니다 (3번 이어서 실패한 뒤)");
    }

    @Test
    @DisplayName("회복한 뒤 다시 실패하면 WARN을 다시 남긴다")
    void warnsAgainAfterRecovery() {
        LiveKitRoomReconciler reconciler = reconciler(true);
        given(roomClient.listRooms())
                .willThrow(new ResourceAccessException("timeout"))
                .willReturn(List.of())
                .willThrow(new ResourceAccessException("refused"));

        for (int i = 0; i < 3; i++) {
            reconciler.reconcile();
        }

        assertThat(lines(Level.WARN))
                .containsExactly(
                        "LiveKit 방 목록을 받지 못해 이번 정리를 건너뜁니다: timeout",
                        "LiveKit이 다시 응답할 때까지 이어지는 정리 실패는 DEBUG로만 남깁니다",
                        "LiveKit 방 목록을 받지 못해 이번 정리를 건너뜁니다: refused",
                        "LiveKit이 다시 응답할 때까지 이어지는 정리 실패는 DEBUG로만 남깁니다");
        assertThat(lines(Level.INFO)).containsExactly("LiveKit이 다시 응답해 정리를 이어 갑니다 (1번 이어서 실패한 뒤)");
    }

    @Test
    @DisplayName("방 하나의 참가자를 받지 못한 것도 실패한 차례로 센다 (방 목록 실패와 같은 상태)")
    void countsRoomFailureAsFailedRound() {
        LiveKitRoomReconciler reconciler = reconciler(true);
        given(roomClient.listRooms()).willReturn(List.of(new LiveKitRoom("island-4", 1)));
        given(roomClient.listParticipants("island-4"))
                .willThrow(new ResourceAccessException("timeout"))
                .willThrow(new ResourceAccessException("timeout"))
                .willReturn(List.of());

        for (int i = 0; i < 3; i++) {
            reconciler.reconcile();
        }

        assertThat(lines(Level.WARN))
                .containsExactly(
                        "LiveKit 방의 참가자를 받지 못해 이 방은 건너뜁니다 (room=island-4): timeout",
                        "LiveKit이 다시 응답할 때까지 이어지는 정리 실패는 DEBUG로만 남깁니다");
        assertThat(lines(Level.DEBUG)).containsExactly("LiveKit 방의 참가자를 받지 못해 이 방은 건너뜁니다 (room=island-4): timeout");
        assertThat(lines(Level.INFO)).containsExactly("LiveKit이 다시 응답해 정리를 이어 갑니다 (2번 이어서 실패한 뒤)");
    }

    @Test
    @DisplayName("실패가 이어지던 중 모르는 예외가 나도 회복으로 보지 않는다 (INFO 없음, 다음 실패는 DEBUG)")
    void unknownExceptionKeepsFailureState() {
        LiveKitRoomReconciler reconciler = reconciler(true);
        given(roomClient.listRooms())
                .willThrow(new ResourceAccessException("timeout"))
                .willThrow(new IllegalStateException("응답을 읽지 못함"))
                .willThrow(new ResourceAccessException("timeout"))
                .willReturn(List.of());

        reconciler.reconcile();
        assertThatThrownBy(reconciler::reconcile).isInstanceOf(IllegalStateException.class);
        reconciler.reconcile();
        reconciler.reconcile();

        assertThat(lines(Level.WARN))
                .containsExactly(
                        "LiveKit 방 목록을 받지 못해 이번 정리를 건너뜁니다: timeout", "LiveKit이 다시 응답할 때까지 이어지는 정리 실패는 DEBUG로만 남깁니다");
        assertThat(lines(Level.DEBUG)).containsExactly("LiveKit 방 목록을 받지 못해 이번 정리를 건너뜁니다: timeout");
        assertThat(lines(Level.INFO)).containsExactly("LiveKit이 다시 응답해 정리를 이어 갑니다 (2번 이어서 실패한 뒤)");
    }

    @Test
    @DisplayName("실패한 적이 없으면 아무 로그도 남기지 않는다")
    void silentWhenHealthy() {
        given(roomClient.listRooms()).willReturn(List.of());

        reconciler(true).reconcile();
        reconciler(true).reconcile();

        assertThat(logs.list).isEmpty();
    }

    @Test
    @DisplayName("LiveKit 설정이 없으면 아무것도 묻지 않는다")
    void skipsWithoutSettings() {
        reconciler(false).reconcile();

        verifyNoInteractions(roomClient, worldFacade);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"island-9, 9", "island-123456, 123456"})
    @DisplayName("섬 방 이름에서 섬 번호를 읽는다")
    void readsIslandIdFromRoomName(String roomName, long expected) {
        assertThat(MediaTokenService.islandIdOf(roomName)).isEqualTo(expected);
        assertThat(MediaTokenService.islandRoom(expected)).isEqualTo(roomName);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "island-",
                "island-0",
                "island-09",
                "island--9",
                "island-+9",
                "island-9-zone-1",
                "island-9 ",
                "island-99999999999999999999",
                "Island-9",
                "lobby"
            })
    @DisplayName("섬의 열린 공간 방이 아니면 섬 번호는 null이다")
    void rejectsOtherRoomNames(String roomName) {
        assertThat(MediaTokenService.islandIdOf(roomName)).isNull();
    }

    private LiveKitRoomReconciler reconciler(boolean configured) {
        LiveKitProperties properties = configured
                ? new LiveKitProperties(
                        "wss://test.livekit.invalid",
                        "test-livekit-key",
                        "test-livekit-secret-0123456789-abcdefghij",
                        Duration.ofMinutes(10))
                : new LiveKitProperties(null, null, null, Duration.ofMinutes(10));
        LiveKitTokenIssuer issuer = new LiveKitTokenIssuer(properties, new AppTime(Clock.systemUTC()));
        return new LiveKitRoomReconciler(issuer, roomClient, worldFacade);
    }

    private List<String> lines(Level level) {
        return logs.list.stream()
                .filter(event -> event.getLevel() == level)
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }
}
