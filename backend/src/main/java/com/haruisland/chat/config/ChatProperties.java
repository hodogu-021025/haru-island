package com.haruisland.chat.config;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 전체 채팅 기록 설정 ({@code app.chat.*}). 보내기 횟수 제한은 {@code app.rate-limit.chat}에 있다.
 *
 * <p>값이 빠지면 서버가 뜰 때 바로 실패한다.
 *
 * @param retentionMonths 메시지(chat_messages)를 남겨 두는 기간(달, 한국 날짜). 이보다 오래된 메시지는 매일 새벽에 지운다 (specs/chat.md)
 */
@Validated
@ConfigurationProperties(prefix = "app.chat")
public record ChatProperties(@Positive int retentionMonths) {}
