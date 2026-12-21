package com.haruisland.common.ratelimit;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 호출 횟수 제한의 한도 ({@code app.rate-limit.*}). 숫자를 바꿀 때는 application.yml만 고칩니다 (specs/rate-limit.md).
 *
 * <p>값이 빠지면 서버가 뜰 때 바로 실패합니다.
 *
 * @param publicApi 닉네임 확인·회원가입·구글 가입·로그인 요청과 구글 로그인 시작, IP 기준
 * @param loginFailure 로그인 실패: {@code window} 안에 {@code limit}번 실패하면 {@code window} 동안 막음, 이메일+IP 기준
 * @param inviteLink 초대 링크 정보 조회, IP 기준
 * @param invite 닉네임 초대 보내기 (새 초대를 만들 때만 셈), 사용자 기준
 * @param aiPerMinute AI 초안·조회, 사용자 기준
 * @param aiPerDay AI 초안·조회의 하루 횟수, 사용자 기준 (날짜는 한국 날짜)
 * @param report 신고 작성, 사용자 기준
 * @param inquiry 문의 작성, 사용자 기준
 * @param paymentOrder 재화 충전 주문 만들기, 사용자 기준
 * @param chat 전체 채팅 보내기(STOMP), 사용자 기준
 * @param chatTyping 쓰는 중 알림(STOMP), 사용자 기준. 채팅 보내기와 따로 세고, 넘으면 에러를 보내지 않고 버린다 (specs/chat.md)
 * @param islandEnter 섬 입장 메시지(STOMP), 사용자 기준
 * @param islandMeeting 섬 회의 요청(STOMP), 사용자 기준. 넘으면 에러를 보내지 않고 버린다 (specs/world.md "회의 알림과 참석")
 * @param scheduleCreate 일정 만들기, 사용자 기준
 * @param tripCreate 여행 만들기, 사용자 기준
 * @param tripPlaceAdd 여행 장소 담기, 사용자 기준
 */
@Validated
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
        @Valid @NotNull RateLimit publicApi,
        @Valid @NotNull RateLimit loginFailure,
        @Valid @NotNull RateLimit inviteLink,
        @Valid @NotNull RateLimit invite,
        @Valid @NotNull RateLimit aiPerMinute,
        @Positive int aiPerDay,
        @Valid @NotNull RateLimit report,
        @Valid @NotNull RateLimit inquiry,
        @Valid @NotNull RateLimit paymentOrder,
        @Valid @NotNull RateLimit chat,
        @Valid @NotNull RateLimit chatTyping,
        @Valid @NotNull RateLimit islandEnter,
        @Valid @NotNull RateLimit islandMeeting,
        @Valid @NotNull RateLimit scheduleCreate,
        @Valid @NotNull RateLimit tripCreate,
        @Valid @NotNull RateLimit tripPlaceAdd) {}
