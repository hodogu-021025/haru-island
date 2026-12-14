package com.haruisland.chat.dto;

import java.util.List;

/** 목록은 배열을 그대로 주지 않고 items로 감싼다. */
public record ChatMessageListResponse(List<ChatMessageResponse> items) {}
