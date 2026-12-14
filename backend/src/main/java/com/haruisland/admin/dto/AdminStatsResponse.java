package com.haruisland.admin.dto;

import com.haruisland.ai.AiTodayUsage;

/**
 * 관리자 대시보드 숫자 (specs/admin.md "대시보드"). 아직 만들 수 없는 값은 null이고, 화면은 "준비 중"으로 보여 준다.
 *
 * @param members 가입자 수 (탈퇴 회원 제외, 정지 회원 포함)
 * @param todaySignups 오늘(한국 날짜) 가입한 회원 수 (그새 탈퇴한 회원 제외)
 * @param todayVisitors 오늘(한국 날짜) 섬에 들어온 사람 수 (Redis {@code dau:{yyyyMMdd}}). Redis를 읽지 못하면 null
 * @param islands 섬 수
 * @param openReports 미처리 신고 수 (처리 전인 OPEN 신고, 섬을 가리지 않음. {@code ChatFacade.countOpenReports})
 * @param openInquiries 미처리 문의 수 (답변을 기다리는 OPEN 문의)
 * @param ai 오늘 AI 호출 수와 무료 하루 한도 대비 사용률
 */
public record AdminStatsResponse(
        long members,
        long todaySignups,
        Long todayVisitors,
        Long islands,
        long openReports,
        Long openInquiries,
        AiTodayUsage ai) {}
