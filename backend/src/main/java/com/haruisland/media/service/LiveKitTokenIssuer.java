package com.haruisland.media.service;

import com.haruisland.common.time.AppTime;
import com.haruisland.media.config.LiveKitProperties;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.WeakKeyException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Map;
import javax.crypto.SecretKey;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * LiveKit 접속 토큰을 만든다 (specs/media.md "토큰 발급").
 *
 * <p>LiveKit 서버 SDK는 쓰지 않는다. SDK가 끌어오는 okhttp 5가 Gemini 클라이언트의 okhttp 4를 바꾸기 때문이다. 토큰은 SDK의
 * {@code AccessToken.toJwt()}와 같은 모양의 JWT를 로그인 토큰과 같은 jjwt로 만든다.
 *
 * <ul>
 *   <li>{@code iss}: API Key. LiveKit은 이것으로 어느 Secret으로 확인할지 고른다
 *   <li>{@code sub}: identity. 회원 번호를 글자로 넣는다. 같은 방에 같은 identity가 다시 들어오면 LiveKit이 앞 연결을 내보낸다
 *   <li>{@code iat}: 만든 시각. LiveKit이 토큰 무효화를 켰을 때 "내보낸 시각보다 먼저 받은 토큰인지"를 이것으로 본다. 없으면 무조건 무효로 봐서, 나갔다가
 *       다시 들어온 사람이 새 토큰으로도 한동안 못 들어간다 (LiveKit {@code auth.go} {@code isTokenRevoked}). LiveKit은 {@code iat}를 유효성 검사에
 *       쓰지 않아서 시계가 조금 틀려도 거부되지 않는다
 *   <li>{@code exp}: 만료 시각
 *   <li>{@code video}: 할 수 있는 일. 이 방({@code room})에 들어가기, 내 소리·영상 내보내기, 남의 것 받기
 * </ul>
 *
 * <p>{@code nbf}(이 시각부터 유효)는 넣지 않는다 (SDK 기본값과 같음). 무효화 검사는 {@code nbf}가 없으면 {@code iat}를 보므로 더 얻는 것이 없고,
 * 우리 서버 시계가 LiveKit보다 1분 넘게 빠르면 막 만든 토큰이 "아직 유효하지 않음"으로 거부된다.
 */
@Slf4j
@Component
public class LiveKitTokenIssuer {

    private final LiveKitProperties properties;
    private final AppTime appTime;

    /** 서명 키. 설정이 없거나 쓸 수 없으면 null이고, 그때는 토큰을 만들지 않는다. */
    private final SecretKey signingKey;

    public LiveKitTokenIssuer(LiveKitProperties properties, AppTime appTime) {
        this.properties = properties;
        this.appTime = appTime;
        this.signingKey = signingKeyOf(properties);
    }

    /** 토큰을 만들 수 있는지. 주소·키·비밀값이 모두 있고 비밀값이 서명에 쓸 만큼 길어야 한다. */
    public boolean isReady() {
        return signingKey != null;
    }

    /** 브라우저가 접속할 LiveKit 주소. 토큰과 함께 프론트에 준다. */
    public String url() {
        return properties.url();
    }

    /**
     * 그 방 하나에만 들어갈 수 있는 토큰을 만든다. 방 이름은 부르는 쪽(서버)이 정한 것만 넘긴다.
     *
     * @throws IllegalStateException 설정이 없어 만들 수 없음 ({@link #isReady}를 먼저 본다)
     */
    public String issue(Long userId, String roomName) {
        return sign(
                Jwts.builder().subject(String.valueOf(userId)),
                Map.of(
                        "room", roomName,
                        "roomJoin", true,
                        "canPublish", true,
                        "canSubscribe", true));
    }

    /**
     * 서버가 LiveKit 서버 API(방에서 내보내기 등)를 부를 때 쓰는 토큰. 그 방 하나를 관리할 수 있다({@code roomAdmin}). SDK의
     * {@code RoomServiceClient}가 만드는 것과 같고, 방에 들어가는 사람이 아니라서 identity가 없다.
     *
     * @throws IllegalStateException 설정이 없어 만들 수 없음 ({@link #isReady}를 먼저 본다)
     */
    public String issueRoomAdmin(String roomName) {
        return sign(Jwts.builder(), Map.of("room", roomName, "roomAdmin", true));
    }

    /**
     * 서버가 LiveKit에 열린 방 목록을 물을 때 쓰는 토큰 ({@code roomList}). 방 목록만 볼 수 있고 어느 방도 관리하거나 들어갈 수 없다. SDK의
     * {@code RoomServiceClient.listRooms}가 만드는 것과 같다.
     *
     * @throws IllegalStateException 설정이 없어 만들 수 없음 ({@link #isReady}를 먼저 본다)
     */
    public String issueRoomList() {
        return sign(Jwts.builder(), Map.of("roomList", true));
    }

    private String sign(JwtBuilder builder, Map<String, Object> videoGrant) {
        if (signingKey == null) {
            throw new IllegalStateException("LiveKit 설정이 없어 토큰을 만들 수 없습니다");
        }
        // JWT의 시각은 초 단위라 여기서 자른다.
        Instant issuedAt = appTime.now().truncatedTo(ChronoUnit.SECONDS);
        return builder.issuer(properties.apiKey())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plus(properties.tokenTtl())))
                .claim("video", videoGrant)
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    /** 설정이 비어 있으면 null. 비밀값이 HS256에 쓰기에 짧으면(32바이트 미만) 앱은 띄우고 ERROR 로그를 남긴 뒤 null. */
    private static SecretKey signingKeyOf(LiveKitProperties properties) {
        if (!properties.isConfigured()) {
            log.info("LiveKit 설정이 없어 음성·화상 토큰을 만들지 않습니다 (요청은 503)");
            return null;
        }
        try {
            return Keys.hmacShaKeyFor(properties.apiSecret().getBytes(StandardCharsets.UTF_8));
        } catch (WeakKeyException e) {
            log.error("LiveKit API Secret이 32바이트보다 짧아 토큰을 만들 수 없습니다 (요청은 503). 키를 다시 확인해 주세요");
            return null;
        }
    }
}
