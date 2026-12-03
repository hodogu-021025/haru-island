package com.haruisland.common.config;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 여러 기능이 같이 쓰는 앱 설정({@code app.*}).
 *
 * <p>값이 빠지거나 형식이 틀리면 요청이 들어온 뒤가 아니라 서버가 뜰 때 바로 실패한다. 기능별 설정은 그 기능 패키지에 record를 따로 만든다.
 *
 * <p><b>비어 있는지만 검사하면 안 된다.</b> 환경변수가 빠지면 Spring은 값을 비우지 않고 {@code ${APP_FRONT_BASE_URL}} 글자를 그대로
 * 넣는다. 그러면 "비어 있지 않음" 검사를 통과해서 앱이 뜨고, 모든 요청이 CORS에서 막힌 채로 배포가 성공한 것처럼 보인다. 그래서 값의 형식을
 * 검사한다.
 *
 * @param allowedOrigins CORS, WebSocket 연결, Origin 검사가 함께 쓰는 허용 Origin 목록
 * @param frontBaseUrl 서버가 프론트로 리다이렉트할 때 앞에 붙이는 주소
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @NotEmpty List<@NotNull @Pattern(regexp = ORIGIN, message = ORIGIN_MESSAGE) String> allowedOrigins,

        @NotNull @Pattern(regexp = ORIGIN, message = ORIGIN_MESSAGE)
        String frontBaseUrl) {

    /** 브라우저가 보내는 Origin과 글자 그대로 비교하므로, 경로나 끝의 '/'가 붙으면 맞지 않는다. */
    static final String ORIGIN = "^https?://[A-Za-z0-9.-]+(:[0-9]{1,5})?$";

    static final String ORIGIN_MESSAGE = "http(s)://호스트[:포트] 형식이어야 합니다 (경로와 끝의 '/' 없이). 환경변수가 빠지지 않았는지 확인하세요";
}
