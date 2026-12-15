package com.haruisland.chat.dto;

import com.haruisland.chat.domain.BannedWord;
import java.time.Instant;

/**
 * 금칙어 하나 (관리자 화면).
 *
 * @param word 저장된 모양 그대로 (앞뒤 공백을 뺀 소문자)
 * @param createdBy 등록한 관리자. 처음부터 들어 있던 기본 금칙어면 null
 */
public record BannedWordResponse(Long id, String word, Long createdBy, Instant createdAt) {

    public static BannedWordResponse from(BannedWord bannedWord) {
        return new BannedWordResponse(
                bannedWord.getId(), bannedWord.getWord(), bannedWord.getCreatedBy(), bannedWord.getCreatedAt());
    }
}
