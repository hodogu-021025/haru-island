package com.haruisland.chat.controller;

import com.haruisland.chat.dto.BannedWordCreateRequest;
import com.haruisland.chat.dto.BannedWordListResponse;
import com.haruisland.chat.dto.BannedWordResponse;
import com.haruisland.chat.service.BannedWordService;
import com.haruisland.common.security.AuthUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 금칙어 관리. {@code /api/admin/**}은 보안 설정에서 ADMIN만 들어온다. 등록·삭제는 조치 이력에 남는다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/banned-words")
public class AdminBannedWordController {

    private final BannedWordService bannedWordService;

    /** 금칙어 전부, 단어 순. 수가 많지 않아 쪽을 나누지 않는다. */
    @GetMapping
    BannedWordListResponse list() {
        return bannedWordService.list();
    }

    /** 이미 등록된 말이면 {@code 409 CONFLICT}. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    BannedWordResponse register(
            @AuthenticationPrincipal AuthUser admin, @Valid @RequestBody BannedWordCreateRequest request) {
        return bannedWordService.register(admin.userId(), request.word());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AuthUser admin, @PathVariable Long id) {
        bannedWordService.delete(admin.userId(), id);
    }
}
