package com.haruisland.chat.service;

import com.haruisland.chat.dto.ChatMessageEvent;

/** 전체 채팅이 저장됐다. 커밋된 뒤 {@link ChatMessagePublisher}가 섬에 뿌린다 (specs/chat.md). */
record ChatMessageSentEvent(Long islandId, ChatMessageEvent message) {}
