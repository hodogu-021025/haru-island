package com.haruisland.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.time.AppTime;
import com.haruisland.media.config.LiveKitProperties;
import com.haruisland.media.domain.MediaErrorCode;
import com.haruisland.world.WorldFacade;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * LiveKit 설정이 없거나 쓸 수 없을 때 (specs/media.md "토큰 발급"). 통합 테스트는 설정이 있는 한 앱을 나눠 쓰므로, 설정을 바꿔 가며 보는 것은
 * 여기서 직접 만든다.
 */
class MediaTokenServiceTest {

    private static final String URL = "wss://test.livekit.invalid";
    private static final String KEY = "test-livekit-key";
    private static final String SECRET = "test-livekit-secret-0123456789-abcdefghij";

    @ParameterizedTest(name = "{3}")
    @CsvSource(
            nullValues = "null",
            value = {
                "null, " + KEY + ", " + SECRET + ", 주소 없음",
                URL + ", '', " + SECRET + ", 키가 빈 글자",
                URL + ", " + KEY + ", '   ', 비밀값이 공백",
                URL + ", " + KEY + ", short-secret, 비밀값이 32바이트보다 짧음"
            })
    @DisplayName("설정이 없거나 쓸 수 없으면 앱은 뜨고, 토큰 요청은 섬을 보기 전에 503 MEDIA_UNAVAILABLE이다")
    void unavailableWithoutUsableSettings(String url, String key, String secret, String caseName) {
        LiveKitTokenIssuer issuer = issuer(url, key, secret);
        WorldFacade worldFacade = mock(WorldFacade.class);
        MediaTokenService service = new MediaTokenService(issuer, worldFacade);

        assertThat(issuer.isReady()).isFalse();
        assertThatThrownBy(() -> service.issueIslandToken(1L, 4L))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(MediaErrorCode.MEDIA_UNAVAILABLE));
        verifyNoInteractions(worldFacade);
        assertThatThrownBy(() -> issuer.issue(1L, "island-4")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("비밀값이 정확히 32바이트면 쓸 수 있다")
    void acceptsSecretOfExactly32Bytes() {
        assertThat(issuer(URL, KEY, "0123456789abcdef0123456789abcdef").isReady())
                .isTrue();
    }

    @Test
    @DisplayName("설정 객체를 로그에 찍어도 비밀값은 나오지 않는다")
    void hidesSecretInToString() {
        assertThat(new LiveKitProperties(URL, KEY, SECRET, Duration.ofMinutes(10)).toString())
                .doesNotContain(SECRET)
                .contains("****");
    }

    private static LiveKitTokenIssuer issuer(String url, String key, String secret) {
        return new LiveKitTokenIssuer(
                new LiveKitProperties(url, key, secret, Duration.ofMinutes(10)), new AppTime(Clock.systemUTC()));
    }
}
