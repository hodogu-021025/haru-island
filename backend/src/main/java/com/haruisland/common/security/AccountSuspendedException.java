package com.haruisland.common.security;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.time.AppTime;
import java.time.Instant;
import java.time.format.DateTimeFormatter;

/** 정지된 계정의 로그인·API 호출 ({@code 403 ACCOUNT_SUSPENDED}). 문구에 정지 기한을 한국 시각으로 넣는다. */
public class AccountSuspendedException extends BusinessException {

    private static final DateTimeFormatter UNTIL =
            DateTimeFormatter.ofPattern("yyyy년 M월 d일 HH:mm").withZone(AppTime.ZONE);

    /**
     * @param until 정지 기한. 기한 없는 정지면 null
     */
    public AccountSuspendedException(Instant until) {
        super(SecurityErrorCode.ACCOUNT_SUSPENDED, message(until));
    }

    private static String message(Instant until) {
        String base = SecurityErrorCode.ACCOUNT_SUSPENDED.message();
        return until == null ? base : base + " (" + UNTIL.format(until) + "까지)";
    }
}
