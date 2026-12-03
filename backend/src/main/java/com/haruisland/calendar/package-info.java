/**
 * 공유 일정과 여행 계획 (여행 계획은 3단계 일정 기능 뒤에 붙임. 지도·장소 검색은 프론트가 카카오맵을 직접 부르고, 서버는 고른 장소만 저장).
 *
 * <p>다른 기능은 이 패키지 바로 아래의 공개 클래스(CalendarFacade)와 그것이 주고받는 record·이벤트만 쓴다. 하위 패키지(controller, service,
 * domain, repository, dto)는 이 기능 안에서만 쓴다.
 */
package com.haruisland.calendar;
