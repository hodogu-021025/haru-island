package com.haruisland.media.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.island.domain.IslandErrorCode;
import com.haruisland.media.domain.MediaErrorCode;
import com.haruisland.media.dto.MediaTokenResponse;
import com.haruisland.world.WorldFacade;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** LiveKit 방 토큰을 내준다 (specs/media.md "토큰 발급"). DB를 쓰지 않아 트랜잭션이 없다. */
@Service
@RequiredArgsConstructor
public class MediaTokenService {

    private final LiveKitTokenIssuer tokenIssuer;
    private final WorldFacade worldFacade;

    /**
     * 섬의 열린 공간 방 토큰.
     *
     * <ul>
     *   <li>LiveKit 설정이 없으면 503 {@code MEDIA_UNAVAILABLE}. 섬은 음성·화상 없이 그대로 쓴다.
     *   <li>요청한 사람이 지금 그 섬에 들어가 있지 않으면 403 {@code NOT_ISLAND_MEMBER} (채팅 보내기와 같은 기준). 섬 멤버라도 들어가 있지
     *       않으면 받지 못한다. 섬에서 나가거나 내보내지면 실시간 연결이 끊기며 바로 들어가 있지 않게 된다.
     *   <li>방 이름은 서버가 {@code islandId}로 만든다. 프론트가 정하게 두면 남의 섬 방 토큰을 받을 수 있다.
     * </ul>
     */
    public MediaTokenResponse issueIslandToken(Long userId, Long islandId) {
        if (!tokenIssuer.isReady()) {
            throw new BusinessException(MediaErrorCode.MEDIA_UNAVAILABLE);
        }
        if (!worldFacade.isIn(userId, islandId)) {
            throw new BusinessException(IslandErrorCode.NOT_ISLAND_MEMBER);
        }
        String roomName = islandRoom(islandId);
        return new MediaTokenResponse(tokenIssuer.url(), tokenIssuer.issue(userId, roomName), roomName);
    }

    private static final String ISLAND_ROOM_PREFIX = "island-";

    /** 섬의 열린 공간 방 이름. */
    static String islandRoom(Long islandId) {
        return ISLAND_ROOM_PREFIX + islandId;
    }

    /**
     * {@link #islandRoom}의 반대: 방 이름이 섬의 열린 공간 방이면 그 섬 번호, 아니면 null ({@code island-9} → 9). 다른 방(앞으로 생길 프라이빗 존
     * 방, 우리가 만들지 않은 방)은 null이다.
     */
    static Long islandIdOf(String roomName) {
        if (roomName == null || !roomName.startsWith(ISLAND_ROOM_PREFIX)) {
            return null;
        }
        return positiveNumberOf(roomName.substring(ISLAND_ROOM_PREFIX.length()));
    }

    /** 앞에 0이나 부호 없이 숫자만 있는 양수면 그 값, 아니면 null. 토큰의 identity(회원 번호)를 읽을 때도 쓴다. */
    static Long positiveNumberOf(String text) {
        if (text == null
                || text.isEmpty()
                || text.startsWith("0")
                || !text.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return null; // long보다 큼
        }
    }
}
