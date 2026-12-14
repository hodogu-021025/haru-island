package com.haruisland.chat.controller;

import com.haruisland.chat.dto.WarningListResponse;
import com.haruisland.chat.dto.WarningResponse;
import com.haruisland.chat.service.WarningService;
import com.haruisland.common.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 내가 받은 경고 (specs/admin.md "경고"). 관리자가 주는 쪽은 {@code AdminReportController}가 맡는다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/me/warnings")
public class MyWarningController {

    private final WarningService warningService;

    /** 내 경고, 최근 것부터. 로그인 후 배너는 {@code ?unconfirmed=true}로 아직 확인하지 않은 것만 받는다. */
    @GetMapping
    WarningListResponse myWarnings(
            @AuthenticationPrincipal AuthUser user, @RequestParam(defaultValue = "false") boolean unconfirmed) {
        return warningService.myWarnings(user.userId(), unconfirmed);
    }

    /** 배너에서 확인을 누른다. 경고가 없어지는 것은 아니고 배너만 사라진다. */
    @PostMapping("/{id}/confirm")
    WarningResponse confirm(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return warningService.confirm(user.userId(), id);
    }
}
