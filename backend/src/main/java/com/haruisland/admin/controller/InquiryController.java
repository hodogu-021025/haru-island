package com.haruisland.admin.controller;

import com.haruisland.admin.dto.CreateInquiryRequest;
import com.haruisland.admin.dto.InquiryListResponse;
import com.haruisland.admin.dto.InquiryResponse;
import com.haruisland.admin.service.InquiryService;
import com.haruisland.common.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 사용자 쪽 문의. 고치기·지우기는 없다. 내 문의만 볼 수 있고 남의 문의는 404다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/inquiries")
public class InquiryController {

    private final InquiryService inquiryService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    InquiryResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody CreateInquiryRequest request) {
        return inquiryService.create(user.userId(), request);
    }

    /** 내 문의, 최근 것부터. 다음 쪽은 받은 마지막 id를 {@code before}로 넘긴다. */
    @GetMapping("/me")
    InquiryListResponse listMine(
            @AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return inquiryService.listMine(user.userId(), before, size);
    }

    @GetMapping("/{id}")
    InquiryResponse getMine(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return inquiryService.getMine(user.userId(), id);
    }
}
