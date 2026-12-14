package com.haruisland.island.repository;

/** 초대 링크가 가리키는 섬과 만든 사람. 잠글 대상을 정하려고 엔티티를 읽지 않고 먼저 읽는다. */
public record InviteLinkRef(Long linkId, Long islandId, Long creatorId) {}
