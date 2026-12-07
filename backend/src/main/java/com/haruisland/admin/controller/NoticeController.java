package com.haruisland.admin.controller;

import com.haruisland.admin.dto.NoticeListResponse;
import com.haruisland.admin.dto.NoticeResponse;
import com.haruisland.admin.service.NoticeService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 공지 보기 (로그인한 회원 모두). 관리자 화면도 이 API로 목록·상세를 본다. 지운 공지는 보이지 않는다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/notices")
public class NoticeController {

    private final NoticeService noticeService;

    /** 첫 쪽에는 고정 공지 전부와 나머지 최근 공지를, 다음 쪽은 받은 마지막 id를 {@code before}로 넘겨 받는다. */
    @GetMapping
    NoticeListResponse list(
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return noticeService.list(before, size);
    }

    @GetMapping("/{id}")
    NoticeResponse get(@PathVariable Long id) {
        return noticeService.get(id);
    }
}
