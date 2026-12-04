package com.haruisland.auth.controller;

import com.haruisland.auth.dto.Nickname;
import com.haruisland.auth.dto.NicknameCheckResponse;
import com.haruisland.auth.dto.SignupRequest;
import com.haruisland.auth.dto.SignupResponse;
import com.haruisland.auth.service.SignupService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 회원가입과 닉네임 중복 확인. 로그인 없이 부를 수 있어서 IP당 호출 횟수를 제한한다 (specs/rate-limit.md). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth")
public class SignupController {

    private final SignupService signupService;

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    @IpRateLimited("signup")
    SignupResponse signUp(@Valid @RequestBody SignupRequest request) {
        return signupService.signUp(request);
    }

    @GetMapping("/check-nickname")
    @IpRateLimited("check-nickname")
    NicknameCheckResponse checkNickname(@RequestParam @NotBlank(message = "닉네임을 입력해 주세요") @Nickname String nickname) {
        return signupService.checkNickname(nickname);
    }
}
