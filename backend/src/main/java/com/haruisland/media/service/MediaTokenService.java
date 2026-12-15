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

    /** 섬의 열린 공간 방 이름. */
    static String islandRoom(Long islandId) {
        return "island-" + islandId;
    }
}
