package com.haruisland.chat.dto;

import java.time.Instant;

/**
 * 받는 사람의 {@code /user/queue/whisper} 로 보내는 귓속말 (specs/chat.md).
 *
 * <p>저장하지 않으므로 id가 없다. 신고도 저장되는 전체 채팅만 받는다.
 *
 * <p>{@code ChatMessageEvent}와 달리 {@code type}이 없다. 그 값은 {@code /topic/island/{islandId}/chat} 한 주소로
 * {@code MESSAGE}와 {@code BLINDED}가 같이 와서 구분하려고 있는 것인데, 이 주소로는 귓속말만 온다.
 *
 * @param content 금칙어를 가린 내용 (specs/admin.md "금칙어")
 */
public record WhisperEvent(Long fromUserId, String fromNickname, String content, Instant sentAt) {}
