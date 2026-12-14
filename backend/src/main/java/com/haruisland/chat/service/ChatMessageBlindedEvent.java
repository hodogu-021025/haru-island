package com.haruisland.chat.service;

/** 관리자가 전체 채팅 메시지를 가렸다. 커밋된 뒤 {@link ChatMessagePublisher}가 섬에 알린다 (specs/admin.md "메시지 가리기"). */
record ChatMessageBlindedEvent(Long islandId, Long messageId) {}
