package com.haruisland.island.service;

import java.time.Instant;

/** 닉네임 초대를 보냈다. 커밋된 뒤 받는 사람에게 알림을 보낸다 ({@link InviteNotifier}). 섬 기능 안에서만 쓴다. */
record InviteSentEvent(
        Long inviteId, Long inviteeId, Long islandId, String islandName, String inviterNickname, Instant expiresAt) {}
