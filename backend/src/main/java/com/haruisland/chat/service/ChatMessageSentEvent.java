package com.haruisland.chat.service;

import com.haruisland.chat.dto.ChatMessageResponse;

/** 전체 채팅을 저장했다. 커밋된 뒤 섬에 뿌린다 ({@link ChatMessagePublisher}). 채팅 기능 안에서만 쓴다. */
record ChatMessageSentEvent(Long islandId, ChatMessageResponse message) {}
