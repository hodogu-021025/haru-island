package com.haruisland.chat.dto;

import com.haruisland.chat.domain.ChatEventType;
import com.haruisland.chat.domain.ChatMessage;
import java.time.Instant;

/**
 * {@code /topic/island/{islandId}/chat} 으로 보내는 새 메시지 (specs/chat.md).
 *
 * <p>예: {@code { "type": "MESSAGE", "id": 99, "userId": 7, "nickname": "민수", "content": "안녕", "sentAt":
 * "2026-12-03T11:15:00Z" }}
 *
 * <p>기록 조회 응답({@link ChatMessageResponse})과 칸이 다르다. 목록은 가린 메시지를 표시해야 해서 {@code blinded}가 필요하지만, 방금
 * 보낸 메시지는 가려졌을 수 없어 여기에는 없다. 반대로 같은 주소로 {@code BLINDED}도 오므로 여기에는 {@code type}이 있어야 한다.
 *
 * @param nickname 보낸 사람 이름. 탈퇴했으면 "탈퇴한 사용자"
 * @param content 금칙어만 {@code ***}로 바꾼 내용 (specs/admin.md "막지 않고 가림")
 */
public record ChatMessageEvent(
        ChatEventType type, Long id, Long userId, String nickname, String content, Instant sentAt) {

    /**
     * @param maskedContent 금칙어를 가린 내용. 원문({@code message.getContent()})을 그대로 내보내는 길을 남기지 않으려고 따로 받는다.
     */
    public static ChatMessageEvent from(ChatMessage message, String maskedContent) {
        return new ChatMessageEvent(
                ChatEventType.MESSAGE,
                message.getId(),
                message.getSender().getId(),
                message.getSender().displayName(),
                maskedContent,
                message.getSentAt());
    }
}
