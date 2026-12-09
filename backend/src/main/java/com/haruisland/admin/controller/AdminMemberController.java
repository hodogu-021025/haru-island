package com.haruisland.admin.controller;

import com.haruisland.admin.dto.AdminMemberDetailResponse;
import com.haruisland.admin.dto.AdminMemberListResponse;
import com.haruisland.admin.service.AdminMemberService;
import com.haruisland.auth.domain.UserStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 회원 검색·상세. 정지·해제는 로그인 기능의 처리가 생긴 뒤에 붙인다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/members")
public class AdminMemberController {

    private final AdminMemberService memberService;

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
}
