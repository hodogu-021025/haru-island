package com.haruisland.chat.dto;

import java.time.Instant;

/**
 * 가까이 있는 사람의 {@code /user/queue/chat/local} 로 보내는 근접 말풍선 (specs/chat.md).
 *
 * <p>저장하지 않으므로 id가 없다. 이 주소로는 근접 말풍선만 오므로 {@code type}도 없다 ({@link WhisperEvent}와 같은 이유).
 *
 * <p>모양은 {@link WhisperEvent}와 같지만 따로 둔다. 귓속말은 한 사람에게, 근접 말풍선은 가까이 있는 모두에게 가는 것이라 뜻이 다르고,
 * 채널마다 record를 하나씩 두는 것이 이 패키지의 방식이다.
 *
 * @param content 금칙어를 가린 내용 (specs/admin.md "금칙어")
 */
public record LocalChatEvent(Long fromUserId, String fromNickname, String content, Instant sentAt) {}
