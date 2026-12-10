package com.haruisland.auth.service;

import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;

/**
 * 커밋 뒤 처리(Redis 표시 쓰기, 로그인 기록 삭제, 연결 끊기)를 실패해도 예외 없이 끝낸다 (CONVENTIONS.md "커밋 뒤에 실행할 일").
 *
 * <p>이미 커밋된 정지·탈퇴를 부른 쪽이 실패로 알면 안 되므로 예외를 던지지 않고 로그만 남긴다. DB가 기준이라 피해는 최대 30분(Access Token
 * 수명)이다: 로그인·재발급은 DB의 상태를 본다.
 */
final class AfterCommitTasks {

    private static final int ATTEMPTS = 2;

    private AfterCommitTasks() {}

    /**
     * 실패하면 한 번 다시 시도한다.
     *
     * @param what 로그에 남길 이름 (예: "정지 표시")
     * @return 성공하면 그 결과, 두 번 모두 실패하면 비어 있는 값
     */
    static <T> Optional<T> attempt(Logger log, String what, Long userId, Supplier<T> action) {
        for (int tried = 1; ; tried++) {
            try {
                return Optional.of(action.get());
            } catch (RuntimeException e) {
                if (tried >= ATTEMPTS) {
                    log.error("{} 실패, DB 기준으로 최대 30분 뒤 반영됨: userId={}", what, userId, e);
                    return Optional.empty();
                }
                log.warn("{} 실패, 한 번 다시 시도: userId={}, cause={}", what, userId, e.toString());
            }
        }
    }

    /** 돌려줄 값이 없는 일을 {@link #attempt}처럼 한 번 다시 시도한다. */
    static void run(Logger log, String what, Long userId, Runnable action) {
        attempt(log, what, userId, () -> {
            action.run();
            return true;
        });
    }

    /**
     * 실시간 연결 끊기처럼 다시 시도하지 않는 일. 실패해도 정지·탈퇴는 그대로이고, 남은 연결은 Access Token이 만료되면 world가 닫는다.
     */
    static void runOnce(Logger log, String what, Long userId, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.warn("{} 실패: userId={}", what, userId, e);
        }
    }
}
