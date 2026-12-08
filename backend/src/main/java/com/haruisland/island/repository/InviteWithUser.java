package com.haruisland.island.repository;

import com.haruisland.auth.domain.User;
import com.haruisland.island.domain.IslandInvite;

/** 초대 한 건과 상대 회원 (보낸 목록이면 받는 사람, 받은 목록이면 보낸 사람). 회원은 읽기용으로만 쓴다. */
public record InviteWithUser(IslandInvite invite, User user) {}
