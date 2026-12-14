package com.haruisland.admin.controller;

import com.haruisland.admin.dto.AdminMemberDetailResponse;
import com.haruisland.admin.dto.AdminMemberListResponse;
import com.haruisland.admin.dto.SuspendMemberRequest;
import com.haruisland.admin.service.AdminMemberService;
import com.haruisland.admin.service.AdminSuspensionService;
import com.haruisland.auth.domain.UserStatus;
import com.haruisland.common.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 회원 검색·상세·정지·해제 (specs/admin.md "계정 관리", "정지"). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/members")
public class AdminMemberController {

    private final AdminMemberService memberService;
    private final AdminSuspensionService suspensionService;

    /**
     * 회원 목록, 최근 가입한 회원부터. 다음 쪽은 받은 마지막 id를 {@code before}로 넘긴다.
     *
     * @param query 닉네임 일부 또는 회원 번호
     */
    @GetMapping
    AdminMemberListResponse search(
            @RequestParam(required = false) @Size(max = 30) String query,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return memberService.search(query, status, before, size);
    }

    @GetMapping("/{userId}")
    AdminMemberDetailResponse detail(@PathVariable Long userId) {
        return memberService.detail(userId);
    }

    /** 정지. 이미 정지 중이면 기한을 새 값으로 바꾼다. 정지한 뒤의 회원 상세를 돌려준다. */
    @PostMapping("/{userId}/suspension")
    AdminMemberDetailResponse suspend(
            @AuthenticationPrincipal AuthUser admin,
            @PathVariable Long userId,
            @Valid @RequestBody SuspendMemberRequest request) {
        return suspensionService.suspend(admin.userId(), userId, request.daysValue(), request.reason());
    }

    /** 정지 해제. 정지 중이 아니어도 오류가 아니다. 해제한 뒤의 회원 상세를 돌려준다. */
    @DeleteMapping("/{userId}/suspension")
    AdminMemberDetailResponse unsuspend(@AuthenticationPrincipal AuthUser admin, @PathVariable Long userId) {
        return suspensionService.unsuspend(admin.userId(), userId);
    }
}
