package com.haruisland.island.repository;

/** 초대를 처리하기 전에 무엇을 잠글지 정하려고 읽는 값. */
public record InviteRef(Long inviteId, Long islandId, Long inviterId, Long inviteeId) {}
