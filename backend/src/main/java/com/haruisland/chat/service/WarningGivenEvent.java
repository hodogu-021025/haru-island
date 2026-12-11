package com.haruisland.chat.service;

import com.haruisland.chat.dto.WarningResponse;

/** 경고를 줬다. 커밋된 뒤 {@link WarningNotifier}가 그 사람에게 알린다 (specs/admin.md "경고"). */
record WarningGivenEvent(Long userId, WarningResponse warning) {}
