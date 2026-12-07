package com.haruisland.chat.controller;

import com.haruisland.chat.dto.ChatMessageListResponse;
import com.haruisland.chat.service.ChatMessageService;
import com.haruisland.common.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/islands/{islandId}/chat-messages")
public class ChatMessageController {

    private final ChatMessageService chatMessageService;

    /** 섬의 채팅 기록. before 없이 부르면 최근 것부터 (최대 50개, 오래된 것이 앞). */
    @GetMapping
    ChatMessageListResponse list(
            @PathVariable Long islandId,
            @AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "50") int size) {
        return chatMessageService.list(islandId, user.userId(), before, size);
    }
}
