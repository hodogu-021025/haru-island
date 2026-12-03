package com.haruisland.common.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 여러 기능이 같이 쓰는 앱 설정({@code app.*}).
 *
 * <p>값이 빠지면 요청이 들어온 뒤가 아니라 서버가 뜰 때 바로 실패한다. 기능별 설정은 그 기능 패키지에 record를 따로 만든다.
 *
 * @param allowedOrigins CORS, WebSocket 연결, Origin 검사가 함께 쓰는 허용 Origin 목록
 * @param frontBaseUrl 서버가 프론트로 리다이렉트할 때 앞에 붙이는 주소
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @NotEmpty List<@NotBlank String> allowedOrigins,
        @NotBlank String frontBaseUrl) {}
