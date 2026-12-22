package com.haruisland.world.dto;

import com.haruisland.world.domain.MeetingPhase;
import java.util.List;

/**
 * 지금 열려 있는 섬 회의 (specs/world.md "회의 알림과 참석").
 *
 * @param hostId 회의를 연 사람 (섬장이 아닐 수 있다)
 * @param presenterId 지금 연설하는 사람(발표자). 처음에는 연 사람이고, 발언권을 넘기면 바뀐다
 * @param phase 모으는 중인지 진행 중인지
 * @param attendees 참석한 사람들 (연 사람 포함, 참석한 순서)
 * @param floorRequests 발언권을 요청하고 기다리는 사람들 (요청한 순서)
 */
public record MeetingState(
        Long hostId, Long presenterId, MeetingPhase phase, List<Long> attendees, List<Long> floorRequests) {}
