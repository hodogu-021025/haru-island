package com.haruisland.admin.controller;

import com.haruisland.admin.domain.InquiryStatus;
import com.haruisland.admin.dto.AdminInquiryListResponse;
import com.haruisland.admin.dto.AdminInquiryResponse;
import com.haruisland.admin.dto.AnswerInquiryRequest;
import com.haruisland.admin.dto.ChangeInquiryStatusRequest;
import com.haruisland.admin.service.AdminInquiryService;
import com.haruisland.common.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 문의 처리. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. 답변과 상태 바꾸기는 조치 이력에 남는다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/inquiries")
public class AdminInquiryController {

    private final AdminInquiryService adminInquiryService;

    /** 문의 목록, 최근 것부터. {@code status}를 비우면 모든 상태. */
    @GetMapping
    AdminInquiryListResponse list(
            @RequestParam(required = false) InquiryStatus status,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return adminInquiryService.list(status, before, size);
    }

    @GetMapping("/{id}")
    AdminInquiryResponse get(@PathVariable Long id) {
        return adminInquiryService.get(id);
    }

    @PostMapping("/{id}/answer")
    AdminInquiryResponse answer(
            @AuthenticationPrincipal AuthUser admin,
            @PathVariable Long id,
            @Valid @RequestBody AnswerInquiryRequest request) {
        return adminInquiryService.answer(admin.userId(), id, request.answer());
    }

    @PatchMapping("/{id}")
    AdminInquiryResponse changeStatus(
            @AuthenticationPrincipal AuthUser admin,
            @PathVariable Long id,
            @Valid @RequestBody ChangeInquiryStatusRequest request) {
        return adminInquiryService.changeStatus(admin.userId(), id, request.status(), request.closeReason());
    }
}
