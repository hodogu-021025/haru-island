package com.haruisland.admin.controller;

import com.haruisland.admin.dto.NoticeRequest;
import com.haruisland.admin.dto.NoticeResponse;
import com.haruisland.admin.service.NoticeService;
import com.haruisland.common.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 공지 쓰기·고치기·지우기. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. 조치는 모두 이력에 남는다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/notices")
public class AdminNoticeController {

    private final NoticeService noticeService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    NoticeResponse create(@AuthenticationPrincipal AuthUser admin, @Valid @RequestBody NoticeRequest request) {
        return noticeService.create(admin.userId(), request);
    }

    @PutMapping("/{id}")
    NoticeResponse update(
            @AuthenticationPrincipal AuthUser admin, @PathVariable Long id, @Valid @RequestBody NoticeRequest request) {
        return noticeService.update(admin.userId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AuthUser admin, @PathVariable Long id) {
        noticeService.delete(admin.userId(), id);
    }
}
