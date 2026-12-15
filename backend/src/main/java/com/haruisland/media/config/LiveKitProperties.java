package com.haruisland.media.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * LiveKit 설정 ({@code app.livekit.*}). specs/media.md "토큰 발급".
 *
 * <p>주소와 키는 비밀값이라 환경변수로만 받는다. 셋 중 하나라도 비어 있으면 앱은 뜨고, 토큰 요청만 503 {@code MEDIA_UNAVAILABLE}이다. 음성·화상을
 * 시험하지 않는 팀원은 비워 두면 된다.
 *
 * @param url 브라우저가 접속할 LiveKit 서버 주소 (예: {@code wss://my-project.livekit.cloud}). 토큰과 함께 프론트에 준다
 * @param apiKey LiveKit API Key. 토큰의 발급자({@code iss})로 넣는다
 * @param apiSecret LiveKit API Secret. 토큰을 HS256으로 서명한다. 서버에만 둔다
 * @param tokenTtl 토큰 유효기간. LiveKit은 방에 들어갈 때만 확인하므로, 이미 들어간 사람은 지나도 끊기지 않는다
 */
@Validated
@ConfigurationProperties(prefix = "app.livekit")
public record LiveKitProperties(
        String url,
        String apiKey,
        String apiSecret,
        @NotNull Duration tokenTtl) {

    /** 주소·키·비밀값이 모두 있는지. 없으면 토큰을 만들지 않는다. */
    public boolean isConfigured() {
        return hasText(url) && hasText(apiKey) && hasText(apiSecret);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** record가 만드는 toString은 비밀값을 그대로 찍는다. 설정 객체가 로그에 찍혀도 새지 않게 가린다. */
    @Override
    public String toString() {
        return "LiveKitProperties[url=" + url + ", apiKey=" + apiKey + ", apiSecret=****, tokenTtl=" + tokenTtl + "]";
    }
}
