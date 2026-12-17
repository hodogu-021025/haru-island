package com.haruisland.media.service;

import com.haruisland.media.client.LiveKitParticipant;
import com.haruisland.media.client.LiveKitRoom;
import com.haruisland.media.client.LiveKitRoomClient;
import com.haruisland.world.WorldFacade;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

/**
 * 섬에는 없는데 LiveKit 방에 남아 있는 사람을 주기마다 내보낸다 (specs/media.md "남은 사람 정리").
 *
 * <p>퇴장하면 내보내기({@link IslandLeftListener})로는 못 막는 경우를 메운다.
 *
 * <ul>
 *   <li>서버가 꺼지거나 다시 켜짐: 음성 연결은 브라우저와 LiveKit이 직접 맺어서 탭이 살아 있으면 남는다. 접속자 목록은 메모리라 다시 켜지면 퇴장 이벤트도
 *       없다.
 *   <li>내보내기 요청이 실패함: 한 번만 보내고 다시 보내지 않는다.
 *   <li>내보낸 사람이 손에 쥔 토큰으로 다시 들어옴: LiveKit Cloud는 내보낼 때 토큰을 무효로 만들지 않는다 (12-16 확인). 토큰은 섬에 있을 때만 주지만,
 *       받아 둔 토큰은 만료(최대 10분)까지 쓸 수 있다.
 * </ul>
 *
 * <p>기준은 {@link WorldFacade#isIn}: 5초 퇴장 대기 중인 사람도 섬에 있는 것으로 보므로 잠깐 끊긴 사람은 내보내지 않는다. 서버가 막 켜졌을 때는 아무도
 * 아직 다시 들어오지 않아 모두 "없음"이 되므로, 켜진 뒤 첫 정리는 다시 붙을 시간({@code app.livekit.reconcile.start-delay})이 지난 뒤에 한다.
 *
 * <p>접속자 목록이 이 서버의 메모리에 있으므로 <b>서버가 한 대일 때</b>만 맞다. 여러 대로 늘리면 다른 서버에 붙은 사람을 내보내게 되니, 접속자 목록을
 * 함께 보는 방법부터 정해야 한다 (specs/world.md 세션 매핑과 같은 문제).
 *
 * <p>같은 이유로 <b>운영 서버에서만 켠다</b> ({@code app.livekit.reconcile.enabled}, 기본은 꺼짐). 운영과 같은 LiveKit 키로 로컬 서버를 띄우면, 로컬의
 * 접속자 목록에는 운영 사용자가 없으므로 켜 두면 운영 방의 사람을 모두 내보낸다.
 *
 * <p>공용 스케줄러(스레드 하나)에서 돈다. LiveKit이 느리면 요청마다 최대 5초 걸리고 그동안 다른 {@code @Scheduled} 작업이 기다린다. 친구끼리 쓰는 섬이라
 * 음성이 켜진 방이 적어서 따로 스레드를 두지 않았다. {@code fixedDelay}라 앞 정리가 끝나야 다음 차례를 센다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.livekit.reconcile.enabled", havingValue = "true")
public class LiveKitRoomReconciler {

    private final LiveKitTokenIssuer tokenIssuer;
    private final LiveKitRoomClient roomClient;
    private final WorldFacade worldFacade;

    /**
     * 이어서 실패한 차례 수. 0이면 지난 차례는 모두 성공했다. 공용 스케줄러(스레드 하나)에서 앞 차례가 끝난 뒤에만 다음 차례가 돌아서 동시에 바뀌지
     * 않는다.
     */
    private int failedRounds;

    /** 이번 차례에 실패가 하나라도 있었는지. 차례가 끝날 때 failedRounds에 반영하고 지운다. */
    private boolean failedThisRound;

    /**
     * 열린 방 중 섬 방이고 사람이 있는 방만 참가자를 보고, 그 섬에 없는 사람을 내보낸다. LiveKit 설정이 없으면 아무것도 하지 않는다.
     *
     * <ul>
     *   <li>방 목록을 받지 못하면 이번 차례를 건너뛴다. 방 하나의 참가자를 받지 못하면 그 방만 건너뛴다. 다음 차례에 다시 본다.
     *   <li>identity가 회원 번호가 아니면(우리가 만든 토큰이 아님) 건드리지 않는다.
     *   <li>실패는 상태가 바뀔 때만 WARN·INFO로 남긴다: 이어서 실패하는 첫 차례의 실패는 WARN, 그 뒤 차례의 실패는 DEBUG, 실패하다가 처음 모두 성공한
     *       차례에 INFO. LiveKit이 오래 내려가 있으면 1분마다 WARN이 찍혀 하루 1440줄이 되기 때문이다. 같은 이유로 예외의 메시지만 남긴다.
     * </ul>
     */
    @Scheduled(
            fixedDelayString = "${app.livekit.reconcile.interval}",
            initialDelayString = "${app.livekit.reconcile.start-delay}")
    public void reconcile() {
        if (!tokenIssuer.isReady()) {
            return;
        }
        try {
            reconcileRooms();
        } catch (RuntimeException e) {
            // 모르는 예외(응답 파싱 등)는 LiveKit이 응답하는지와 관계없으니 성공도 실패도 아닌 것으로 보고 상태를 그대로 둔다.
            // 끝까지 돈 차례로 치면 실패가 이어지는 중에도 회복 INFO를 남기고 횟수를 0으로 되돌린다. 예외는 스케줄러가 ERROR로 남긴다.
            failedThisRound = false;
            throw e;
        }
        finishRound();
    }

    private void reconcileRooms() {
        List<LiveKitRoom> rooms;
        try {
            rooms = roomClient.listRooms();
        } catch (RestClientException e) {
            logFailure("LiveKit 방 목록을 받지 못해 이번 정리를 건너뜁니다: {}", e.getMessage());
            return;
        }
        int removed = 0;
        for (LiveKitRoom room : rooms) {
            Long islandId = MediaTokenService.islandIdOf(room.name());
            if (islandId == null || room.numParticipants() == 0) {
                continue;
            }
            removed += removeAbsent(room.name(), islandId);
        }
        if (removed > 0) {
            log.info("섬에 없는데 음성·화상 방에 남은 사람에게 내보내기를 {}건 보냈습니다", removed);
        }
    }

    /** 그 방에서 섬에 없는 사람을 내보내고 그 수를 돌려준다. */
    private int removeAbsent(String roomName, Long islandId) {
        List<LiveKitParticipant> participants;
        try {
            participants = roomClient.listParticipants(roomName);
        } catch (RestClientException e) {
            logFailure("LiveKit 방의 참가자를 받지 못해 이 방은 건너뜁니다 (room={}): {}", roomName, e.getMessage());
            return 0;
        }
        int removed = 0;
        for (LiveKitParticipant participant : participants) {
            Long userId = MediaTokenService.positiveNumberOf(participant.identity());
            if (userId == null || worldFacade.isIn(userId, islandId)) {
                continue;
            }
            roomClient.removeParticipant(roomName, userId);
            removed++;
        }
        return removed;
    }

    /**
     * 실패를 남긴다. 이어서 실패하는 첫 차례면 WARN(그 차례의 실패는 모두), 그 뒤 차례면 DEBUG. LiveKit이 오래 내려가 있어도 WARN은 처음 한 번만 찍힌다.
     */
    private void logFailure(String format, Object... args) {
        failedThisRound = true;
        if (failedRounds == 0) {
            log.warn(format, args);
        } else {
            log.debug(format, args);
        }
    }

    /** 차례를 마친다. 실패하다가 처음 모두 성공한 차례면 INFO로 회복을 남긴다. */
    private void finishRound() {
        if (failedThisRound) {
            if (failedRounds == 0) {
                log.warn("LiveKit이 다시 응답할 때까지 이어지는 정리 실패는 DEBUG로만 남깁니다");
            }
            failedRounds++;
        } else if (failedRounds > 0) {
            log.info("LiveKit이 다시 응답해 정리를 이어 갑니다 ({}번 이어서 실패한 뒤)", failedRounds);
            failedRounds = 0;
        }
        failedThisRound = false;
    }
}
