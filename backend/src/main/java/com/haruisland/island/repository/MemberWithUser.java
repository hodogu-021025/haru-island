package com.haruisland.island.repository;

import com.haruisland.auth.domain.User;
import com.haruisland.island.domain.IslandMember;

/** 섬 소속 한 줄과 그 회원. 멤버 목록에 닉네임을 함께 보여 줄 때 한 번에 읽는다. 회원은 읽기용으로만 쓴다. */
public record MemberWithUser(IslandMember member, User user) {}
