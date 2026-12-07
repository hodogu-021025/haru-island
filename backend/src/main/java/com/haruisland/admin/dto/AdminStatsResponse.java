package com.haruisland.admin.dto;

import com.haruisland.ai.AiTodayUsage;

/**
 * 관리자 대시보드 숫자 (specs/admin.md "대시보드"). 아직 만들 수 없는 값은 null이고, 화면은 "준비 중"으로 보여 준다.
 *
 * @param members 가입자 수 (탈퇴 회원 제외, 정지 회원 포함)
 * @param todaySignups 오늘(한국 날짜) 가입한 회원 수 (그새 탈퇴한 회원 제외)
 * @param todayVisitors 오늘 접속자 수. 섬 입장 때 세는 기능(Redis {@code dau:{yyyyMMdd}})이 생기기 전에는 null
 * @param islands 전체 섬 수 ({@code IslandFacade.countIslands()}). 회원마다 내 섬이 하나라 가입자 수와 거의 같다
 * @param openReports 미처리 신고 수. 신고 기능이 생기기 전에는 null
 * @param openInquiries 미처리 문의 수. 문의 기능이 생기기 전에는 null
 * @param ai 오늘 AI 호출 수와 무료 하루 한도 대비 사용률
 */
public record AdminStatsResponse(
        long members,
        long todaySignups,
        Long todayVisitors,
        Long islands,
        Long openReports,
        Long openInquiries,
        AiTodayUsage ai) {}
