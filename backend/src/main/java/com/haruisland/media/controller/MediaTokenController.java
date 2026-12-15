package com.haruisland.media.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.media.dto.MediaTokenResponse;
import com.haruisland.media.service.MediaTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** LiveKit 방 토큰 발급 (specs/media.md "토큰 발급"). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/livekit")
public class MediaTokenController {

    private final MediaTokenService mediaTokenService;

    /** 섬의 열린 공간 방 토큰. 저장하는 것이 없으므로 200이다. */
    @PostMapping("/islands/{islandId}/token")
    MediaTokenResponse islandToken(@PathVariable Long islandId, @AuthenticationPrincipal AuthUser user) {
        return mediaTokenService.issueIslandToken(user.userId(), islandId);
    }
}
