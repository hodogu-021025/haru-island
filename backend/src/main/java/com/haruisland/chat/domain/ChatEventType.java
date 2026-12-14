package com.haruisland.chat.domain;

/**
 * 섬 채팅 채널({@code /topic/island/{islandId}/chat})로 알리는 일 (specs/chat.md).
 *
 * <p>한 주소로 여러 종류가 오므로 받는 쪽이 {@code type}으로 구분한다.
 */
public enum ChatEventType {
    /** 새 메시지 */
    MESSAGE,
    /** 관리자가 메시지를 가림 (specs/admin.md "메시지 가리기"). 아직 보내는 코드는 없다 — 할 일 29번 */
    BLINDED
}
