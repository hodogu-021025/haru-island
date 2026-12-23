package com.haruisland.admin.controller;

import com.haruisland.admin.dto.AdminSessionListResponse;
import com.haruisland.admin.service.AdminSessionService;
import com.haruisland.common.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 접속 세션: 현재 접속자 목록과 강제 접속 종료 (specs/admin.md "현재 접속자", "강제 접속 종료"). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/sessions")
public class AdminSessionController {

    private final AdminSessionService sessionService;

    @GetMapping
    AdminSessionListResponse list() {
        return sessionService.list();
    }

    /** 그 회원의 실시간 연결을 끊는다 (close 4008). 접속해 있지 않으면 404. */
    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void forceDisconnect(@AuthenticationPrincipal AuthUser admin, @PathVariable Long userId) {
        sessionService.forceDisconnect(admin.userId(), userId);
    }
}
