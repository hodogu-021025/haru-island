package com.haruisland.world.dto;

import java.time.Instant;
import java.util.List;

/**
 * 섬에 들어온 사람에게 {@code /user/queue/island/snapshot}으로 한 번 보내는 그 섬의 현재 상태 (specs/island.md의 섬 입장).
 *
 * @param islandId 들어온 섬
 * @param users 지금 그 섬에 있는 사람 모두 (들어온 사람 자신 포함). 마지막 위치와 아바타 캐릭터·펫
 * @param theme 섬 테마 이름 (상점 테마 코드, 예: sunset. {@code IslandFacade.themeName}으로 꺼냄). null이면 기본 테마. 들어온 뒤
 *     바뀌면 presence 채널의 {@code THEME}으로 알린다
 * @param serverTime 서버 시각. 섬지기 위치 계산에 쓴다 (specs/ai.md)
 * @param meeting 그 섬 회의의 현재 상태 (specs/world.md "회의 알림과 참석"). 회의가 없어도 번호({@code seq})는 담아 보낸다
 */
public record IslandSnapshot(
        Long islandId, List<PresentUser> users, String theme, Instant serverTime, MeetingEvent meeting) {}
