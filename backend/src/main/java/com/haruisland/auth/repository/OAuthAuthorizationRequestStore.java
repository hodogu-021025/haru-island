package com.haruisland.auth.repository;

import com.haruisland.auth.domain.OAuthMode;
import com.haruisland.auth.domain.OAuthTimeouts;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

/**
 * 구글로 보낸 인가 요청(state 등)과 그 용도({@link OAuthMode})를 구글에서 돌아올 때까지 보관한다 (키 {@code oauth2-auth-request:{ID}},
 * 3분).
 *
 * <p>Spring은 기본으로 서버 세션에 두지만, 세션을 쓰지 않으려고(서버를 늘려도 콜백이 다른 서버로 가서 실패하지 않게) Redis에 둔다. 쿠키에
 * 통째로 넣지 않는 것은 쿠키 내용을 사용자가 고칠 수 있기 때문이다 (나중에 계정 연결에서 회원 번호가 들어간다).
 */
@Repository
@RequiredArgsConstructor
public class OAuthAuthorizationRequestStore {

    private static final String KEY_PREFIX = "oauth2-auth-request:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    /** @return 쿠키에 넣을 ID */
    public String save(OAuth2AuthorizationRequest request, OAuthMode mode) {
        String id = UUID.randomUUID().toString();
        redisTemplate
                .opsForValue()
                .set(key(id), objectMapper.writeValueAsString(Stored.from(request, mode)), OAuthTimeouts.AUTH_REQUEST);
        return id;
    }

    /** 꺼내지 않고 본다. */
    public Optional<StoredAuthorizationRequest> find(String id) {
        return isBlank(id)
                ? Optional.empty()
                : parse(redisTemplate.opsForValue().get(key(id)));
    }

    /** 꺼내면서 지운다. 같은 인가 요청으로 두 번 로그인할 수 없다. */
    public Optional<StoredAuthorizationRequest> take(String id) {
        return isBlank(id)
                ? Optional.empty()
                : parse(redisTemplate.opsForValue().getAndDelete(key(id)));
    }

    /** 쿠키가 없으면 Redis를 묻지 않는다. */
    private static boolean isBlank(String id) {
        return id == null || id.isBlank();
    }

    private Optional<StoredAuthorizationRequest> parse(String json) {
        return Optional.ofNullable(json)
                .map(value -> objectMapper.readValue(value, Stored.class).toResult());
    }

    private static String key(String id) {
        return KEY_PREFIX + id;
    }

    /** 보관한 인가 요청과 그 용도. */
    public record StoredAuthorizationRequest(OAuth2AuthorizationRequest request, OAuthMode mode) {}

    /**
     * Redis에 JSON으로 쓰는 모양. Java 직렬화를 쓰지 않으려고 인가 요청의 값을 그대로 옮긴다.
     *
     * <p>{@code additionalParameters}·{@code attributes}에는 Spring이 넣는 문자열(nonce, PKCE 값, 등록 ID)만 들어 있다.
     */
    record Stored(
            OAuthMode mode,
            String authorizationUri,
            String clientId,
            String redirectUri,
            Set<String> scopes,
            String state,
            Map<String, Object> additionalParameters,
            Map<String, Object> attributes,
            String authorizationRequestUri) {

        static Stored from(OAuth2AuthorizationRequest request, OAuthMode mode) {
            return new Stored(
                    mode,
                    request.getAuthorizationUri(),
                    request.getClientId(),
                    request.getRedirectUri(),
                    request.getScopes(),
                    request.getState(),
                    request.getAdditionalParameters(),
                    request.getAttributes(),
                    request.getAuthorizationRequestUri());
        }

        StoredAuthorizationRequest toResult() {
            OAuth2AuthorizationRequest request = OAuth2AuthorizationRequest.authorizationCode()
                    .authorizationUri(authorizationUri)
                    .clientId(clientId)
                    .redirectUri(redirectUri)
                    .scopes(scopes)
                    .state(state)
                    .additionalParameters(additionalParameters)
                    .attributes(attributes)
                    .authorizationRequestUri(authorizationRequestUri)
                    .build();
            return new StoredAuthorizationRequest(request, mode);
        }
    }
}
