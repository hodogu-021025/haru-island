package com.haruisland.chat.controller;

import com.haruisland.chat.service.ChatMessageBlindService;
import com.haruisland.common.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 채팅 관리. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. 가리기는 조치 이력에 남는다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/chat-messages")
public class AdminChatMessageController {

    private final ChatMessageBlindService chatMessageBlindService;

    /** 메시지를 가린다. 이미 가린 메시지여도 204다 (결과가 같다). 없는 메시지면 {@code 404 NOT_FOUND}. */
    @PostMapping("/{id}/blind")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void blind(@AuthenticationPrincipal AuthUser admin, @PathVariable Long id) {
        chatMessageBlindService.blind(admin.userId(), id);
    }
}
