package com.haruisland.chat.dto;

import com.haruisland.chat.domain.ChatEventType;

/**
 * {@code /topic/island/{islandId}/chat} 으로 보내는 "관리자가 이 메시지를 가렸다" (specs/admin.md "메시지 가리기").
 *
 * <p>예: {@code { "type": "BLINDED", "messageId": 99 }}
 *
 * <p>새 메시지({@link ChatMessageEvent})와 같은 주소로 가므로 받는 쪽이 {@code type}으로 구분한다. 화면은 그 메시지의 내용을 안내 문구로 바꾼다.
 */
public record ChatBlindedEvent(ChatEventType type, Long messageId) {

    public static ChatBlindedEvent of(Long messageId) {
        return new ChatBlindedEvent(ChatEventType.BLINDED, messageId);
    }
}
