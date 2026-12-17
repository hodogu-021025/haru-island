package com.haruisland.chat.dto;

/**
 * 가까이 있는 사람의 {@code /user/queue/chat/typing} 으로 보내는 "쓰는 중" 알림 (specs/chat.md "쓰는 중 표시").
 *
 * <p>저장하지 않는다. 무엇을 쓰는지는 담지 않고 쓰는 중인지만 알린다. 닉네임도 담지 않는다. 받는 화면은 이 번호의 아바타 머리 위에 표시만
 * 띄우면 되고, 그 아바타의 이름은 이미 알고 있다.
 *
 * @param userId 쓰고 있는 사람
 * @param typing 쓰고 있으면 true, 그만 썼으면 false
 */
public record TypingEvent(Long userId, boolean typing) {}
