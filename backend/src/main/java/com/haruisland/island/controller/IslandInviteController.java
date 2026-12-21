package com.haruisland.island.controller;

import com.haruisland.common.security.AuthUser;
import com.haruisland.island.dto.InviteRequest;
import com.haruisland.island.dto.MyIslandResponse;
import com.haruisland.island.dto.ReceivedInviteListResponse;
import com.haruisland.island.dto.SentInviteListResponse;
import com.haruisland.island.dto.SentInviteResponse;
import com.haruisland.island.service.IslandInviteService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 닉네임 초대 (specs/island.md "초대 흐름"). */
@RestController
@RequiredArgsConstructor
public class IslandInviteController {

    private final IslandInviteService inviteService;

    /** 섬이 보낸 대기 중 초대. 섬장만. */
    @GetMapping("/api/islands/{islandId}/invites")
    SentInviteListResponse sentInvites(@PathVariable Long islandId, @AuthenticationPrincipal AuthUser user) {
        return inviteService.sentInvites(islandId, user.userId());
    }

    /** 닉네임으로 초대. 섬장만. 같은 사람에게 이미 유효한 초대가 있으면 그 초대를 돌려준다. */
    @PostMapping("/api/islands/{islandId}/invites")
    @ResponseStatus(HttpStatus.CREATED)
    SentInviteResponse invite(
            @PathVariable Long islandId,
            @AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody InviteRequest request) {
        return inviteService.invite(islandId, user.userId(), request.nickname());
    }

    /** 대기 중 초대 취소. 섬장만. */
    @DeleteMapping("/api/islands/{islandId}/invites/{inviteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable Long islandId, @PathVariable Long inviteId, @AuthenticationPrincipal AuthUser user) {
        inviteService.cancel(islandId, inviteId, user.userId());
    }

    /** 내가 받은 대기 중 초대. */
    @GetMapping("/api/invites")
    ReceivedInviteListResponse receivedInvites(@AuthenticationPrincipal AuthUser user) {
        return inviteService.receivedInvites(user.userId());
    }

    /** 초대 수락. 들어간 섬을 돌려준다. */
    @PostMapping("/api/invites/{inviteId}/accept")
    MyIslandResponse accept(@PathVariable Long inviteId, @AuthenticationPrincipal AuthUser user) {
        return inviteService.accept(inviteId, user.userId());
    }

    /** 초대 거절. */
    @PostMapping("/api/invites/{inviteId}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void decline(@PathVariable Long inviteId, @AuthenticationPrincipal AuthUser user) {
        inviteService.decline(inviteId, user.userId());
    }

    /** 초대 거절과 함께 그 섬의 초대를 하루 동안 받지 않기. */
    @PostMapping("/api/invites/{inviteId}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void block(@PathVariable Long inviteId, @AuthenticationPrincipal AuthUser user) {
        inviteService.block(inviteId, user.userId());
    }
}
