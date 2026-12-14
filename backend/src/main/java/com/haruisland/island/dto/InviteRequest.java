package com.haruisland.island.dto;

import com.haruisland.common.validation.NotBlankText;
import jakarta.validation.constraints.Size;

/** 닉네임으로 초대. 닉네임은 대소문자를 무시하고 찾는다. */
public record InviteRequest(
        @NotBlankText(message = "닉네임을 입력해 주세요") @Size(max = 30, message = "닉네임이 너무 깁니다")
        String nickname) {}
