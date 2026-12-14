package com.haruisland.support.web;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 공통 예외 처리를 확인하려고 테스트에서만 쓰는 API. 테스트 코드에만 있어서 실제 앱에는 들어가지 않는다. */
@RestController
@RequestMapping("/api/_probe")
public class ExceptionProbeController {

    public record ProbeRequest(@NotBlank String name, Instant at) {}

    @Getter
    @Accessors(fluent = true)
    @RequiredArgsConstructor
    public enum ProbeErrorCode implements ErrorCode {
        PROBE_REJECTED(HttpStatus.CONFLICT, "기본 문구");

        private final HttpStatus status;
        private final String message;
    }

    @PostMapping("/body")
    ProbeRequest body(@Valid @RequestBody ProbeRequest request) {
        return request;
    }

    @GetMapping("/param")
    String param(@RequestParam int size) {
        return "ok " + size;
    }

    @GetMapping("/business")
    void business() {
        throw new BusinessException(ProbeErrorCode.PROBE_REJECTED, "상황에 맞는 문구");
    }

    @GetMapping("/conflict")
    void conflict() {
        throw new DataIntegrityViolationException("duplicate key value: email=someone@example.com");
    }

    @GetMapping("/stale")
    void stale() {
        throw new ObjectOptimisticLockingFailureException("Schedule", 42L);
    }

    @GetMapping("/unexpected")
    void unexpected() {
        throw new IllegalStateException("내부 정보 secret-detail");
    }
}
