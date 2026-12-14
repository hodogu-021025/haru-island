package com.haruisland.chat.dto;

import com.haruisland.chat.domain.ChatMessage;
import java.time.Instant;

/**
 * 채팅 메시지 하나.
 *
 * @param senderName 보낸 사람 이름. 탈퇴했으면 "탈퇴한 사용자"
 * @param content 가린 메시지면 원문 대신 안내 문구
 */
public record ChatMessageResponse(
        Long id, Long senderId, String senderName, String content, boolean blinded, Instant sentAt) {

    /** 관리자가 가린 메시지에 원문 대신 보여 주는 문구 (specs/chat.md). */
    private static final String BLINDED_CONTENT = "관리자가 가린 메시지입니다";

    public static ChatMessageResponse from(ChatMessage message) {
        return new ChatMessageResponse(
                message.getId(),
                message.getSender().getId(),
                message.getSender().displayName(),
                message.isBlinded() ? BLINDED_CONTENT : message.getContent(),
                message.isBlinded(),
                message.getSentAt());
    }
}
