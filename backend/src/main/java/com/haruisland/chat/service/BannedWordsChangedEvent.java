package com.haruisland.chat.service;

/** 금칙어가 등록되거나 지워졌다. 커밋된 뒤 {@link BannedWordReloader}가 메모리의 목록을 다시 읽는다 (specs/admin.md "금칙어"). */
record BannedWordsChangedEvent() {}
