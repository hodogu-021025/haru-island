package com.haruisland.world.dto;

import com.haruisland.world.domain.MeetingPhase;
import java.util.List;

/**
 * 지금 열려 있는 섬 회의 (specs/world.md "회의 알림과 참석").
 *
 * @param hostId 회의를 연 사람 (섬장이 아닐 수 있다). 발표자이기도 하다
 * @param phase 모으는 중인지 진행 중인지
 * @param attendees 참석한 사람들 (연 사람 포함, 참석한 순서)
 */
public record MeetingState(Long hostId, MeetingPhase phase, List<Long> attendees) {}
