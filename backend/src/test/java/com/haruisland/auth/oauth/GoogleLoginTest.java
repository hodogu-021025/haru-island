package com.haruisland.auth.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.GoogleIdentity;
import com.haruisland.auth.domain.OAuthMode;
import com.haruisland.auth.domain.SocialAccount;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.repository.OAuthSignupTicketStore;
import com.haruisland.auth.repository.SocialAccountRepository;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.TestUsers;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 구글 로그인 시작·콜백과 돌아온 뒤 처리 (specs/auth.md "구글 로그인").
 *
 * <p>테스트는 구글을 실제로 부르지 않는다. 시작은 구글로 보내는 주소와 쿠키·Redis까지, 콜백은 구글과 토큰을 바꾸기 전에 실패하는 경우까지 확인한다.
 * 구글이 확인해 준 뒤의 처리는 성공 처리기를 직접 불러 확인한다. 회원은 실제로 커밋되므로 테스트마다 다른 sub·닉네임을 쓴다.
 */
@IntegrationTest
class GoogleLoginTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String FRONT = "http://localhost:5173";
    private static final String HASH = "$2a$10$abcdefghijklmnopqrstuuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    GoogleLoginSuccessHandler successHandler;

    @Autowired
    UserRepository userRepository;

    @Autowired
    SocialAccountRepository socialAccountRepository;

    @Autowired
    OAuthSignupTicketStore ticketStore;

    @Autowired
    JdbcTemplate jdbcTemplate;

    /** 이 테스트가 만든 회원. 실제로 커밋하므로 끝나면 지운다. */
    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        TestUsers.delete(jdbcTemplate, redisTemplate, createdUserIds);
    }

    // ---------------------------------------------------------------- 시작

    @Test
    @DisplayName("시작하면 인가 요청을 Redis에 두고 쿠키에는 ID만 넣고, 고정된 리디렉션 URI와 openid·profile·email 범위로 구글에 보낸다. 세션은 만들지 않는다")
    void startsLogin() throws Exception {
        MvcResult result = mockMvc.perform(get("/oauth2/authorization/google"))
                .andExpect(status().isFound())
                .andReturn();

        URI location = URI.create(result.getResponse().getRedirectedUrl());
        assertThat(location.getHost()).isEqualTo("accounts.google.com");
        Map<String, String> query =
                UriComponentsBuilder.fromUri(location).build().getQueryParams().toSingleValueMap();
        assertThat(query.get("client_id")).isEqualTo("test-google-client-id");
        assertThat(decode(query.get("redirect_uri"))).isEqualTo(FRONT + "/login/oauth2/code/google");
        assertThat(decode(query.get("scope"))).isEqualTo("openid profile email");
        assertThat(query.get("state")).isNotBlank();

        String cookie = setCookie(result, "oauth2_auth_request");
        assertThat(cookie).contains("Path=/;", "Max-Age=180", "Secure", "HttpOnly", "SameSite=Lax");
        String id = cookieValue(cookie);
        assertThat(redisTemplate.getExpire("oauth2-auth-request:" + id)).isBetween(1L, 180L);
        assertThat(redisTemplate.opsForValue().get("oauth2-auth-request:" + id))
                .as("Redis에는 state와 용도를 둔다")
                .contains(decode(query.get("state")), "LOGIN");

        assertThat(result.getRequest().getSession(false)).as("세션을 만들지 않는다").isNull();
        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).noneMatch(c -> c.startsWith("JSESSIONID"));
    }

    @Test
    @DisplayName("등록되지 않은 제공자(키가 없을 때의 구글과 같은 경로)로 시작하면 백엔드 오류 화면이 아니라 프론트 로그인 화면으로 OAUTH_FAILED")
    void unknownProviderRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/oauth2/authorization/unknown"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(FRONT + "/login?error=OAUTH_FAILED"));
    }

    @Test
    @DisplayName("같은 IP가 1분에 20번 넘게 시작하면 인가 요청을 저장하지 않고 프론트 로그인 화면으로 TOO_MANY_REQUESTS")
    void limitsStartsPerIp() throws Exception {
        String ip = "203.0.113." + (SEQ.incrementAndGet() % 250 + 1);
        for (int i = 0; i < 20; i++) {
            MvcResult ok = mockMvc.perform(get("/oauth2/authorization/google").with(remoteAddr(ip)))
                    .andExpect(status().isFound())
                    .andReturn();
            assertThat(ok.getResponse().getRedirectedUrl()).startsWith("https://accounts.google.com/");
        }

        MvcResult limited = mockMvc.perform(get("/oauth2/authorization/google").with(remoteAddr(ip)))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(FRONT + "/login?error=TOO_MANY_REQUESTS"))
                .andReturn();
        assertThat(limited.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .as("새 인가 요청 쿠키를 주지 않는다 (지우는 쿠키만)")
                .filteredOn(c -> c.startsWith("oauth2_auth_request="))
                .allMatch(c -> c.contains("Max-Age=0"));

        mockMvc.perform(get("/oauth2/authorization/google").with(remoteAddr("203.0.113.251")))
                .andExpect(status().isFound())
                .andExpect(result -> assertThat(result.getResponse().getRedirectedUrl())
                        .as("다른 IP는 따로 센다")
                        .startsWith("https://accounts.google.com/"));
    }

    @Test
    @DisplayName("키가 없으면 등록된 구글 클라이언트가 없다 (서버는 뜬다)")
    void noClientWithoutKeys() {
        GoogleOAuthConfig config = new GoogleOAuthConfig();
        var withoutKeys = config.clientRegistrationRepository(
                new GoogleOAuthProperties("", ""),
                new com.haruisland.common.config.AppProperties(List.of(FRONT), FRONT));
        assertThat(withoutKeys.findByRegistrationId("google")).isNull();
    }

    // ---------------------------------------------------------------- 콜백

    @Test
    @DisplayName("인가 요청 쿠키 없이 콜백이 오면 OAUTH_FAILED")
    void callbackWithoutAuthorizationRequest() throws Exception {
        mockMvc.perform(get("/login/oauth2/code/google").param("code", "c").param("state", "s"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(FRONT + "/login?error=OAUTH_FAILED"));
    }

    @Test
    @DisplayName("state가 다르면 OAUTH_FAILED이고, 인가 요청은 한 번 꺼내면 Redis에서 사라진다")
    void callbackWithWrongState() throws Exception {
        MvcResult start = mockMvc.perform(get("/oauth2/authorization/google")).andReturn();
        String id = cookieValue(setCookie(start, "oauth2_auth_request"));

        MvcResult callback = mockMvc.perform(get("/login/oauth2/code/google")
                        .param("code", "c")
                        .param("state", "다른-state")
                        .cookie(new Cookie("oauth2_auth_request", id)))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(FRONT + "/login?error=OAUTH_FAILED"))
                .andReturn();

        assertThat(redisTemplate.hasKey("oauth2-auth-request:" + id)).isFalse();
        assertThat(setCookie(callback, "oauth2_auth_request")).contains("Max-Age=0");
    }

    @Test
    @DisplayName("인가 요청을 꺼내기 전에 실패해도(state 없음) 쿠키와 Redis의 인가 요청을 지운다")
    void callbackWithoutStateRemovesAuthorizationRequest() throws Exception {
        MvcResult start = mockMvc.perform(get("/oauth2/authorization/google")).andReturn();
        String id = cookieValue(setCookie(start, "oauth2_auth_request"));

        MvcResult callback = mockMvc.perform(get("/login/oauth2/code/google")
                        .param("code", "c")
                        .cookie(new Cookie("oauth2_auth_request", id)))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(FRONT + "/login?error=OAUTH_FAILED"))
                .andReturn();

        assertThat(redisTemplate.hasKey("oauth2-auth-request:" + id)).isFalse();
        assertThat(callback.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .filteredOn(c -> c.startsWith("oauth2_auth_request="))
                .singleElement()
                .asString()
                .contains("Max-Age=0");
    }

    @Test
    @DisplayName("구글 동의를 취소하고 돌아오면(error=access_denied) OAUTH_FAILED")
    void callbackWithAccessDenied() throws Exception {
        MvcResult start = mockMvc.perform(get("/oauth2/authorization/google")).andReturn();
        String id = cookieValue(setCookie(start, "oauth2_auth_request"));
        String state =
                decode(UriComponentsBuilder.fromUriString(start.getResponse().getRedirectedUrl())
                        .build()
                        .getQueryParams()
                        .getFirst("state"));

        mockMvc.perform(get("/login/oauth2/code/google")
                        .param("error", "access_denied")
                        .param("state", state)
                        .cookie(new Cookie("oauth2_auth_request", id)))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(FRONT + "/login?error=OAUTH_FAILED"));
    }

    // ---------------------------------------------------------------- 돌아온 뒤

    @Test
    @DisplayName("처음 온 구글 계정이면 가입 티켓을 Redis에 두고 티켓 쿠키와 함께 /oauth/nickname으로 보낸다. 회원은 아직 만들지 않고, 남은 로그인은 지운다")
    void newGoogleAccountGoesToNickname() throws Exception {
        String sub = uniqueSub();

        MockHttpServletResponse response = succeed(sub, "new@example.com", OAuthMode.LOGIN);

        assertThat(response.getRedirectedUrl()).isEqualTo(FRONT + "/oauth/nickname");
        String cookie = setCookie(response, "oauth_signup");
        assertThat(cookie).contains("Path=/api/auth/oauth;", "Max-Age=600", "Secure", "HttpOnly", "SameSite=Lax");
        assertThat(ticketStore.find(cookieValue(cookie))).contains(new GoogleIdentity(sub, "new@example.com"));
        assertThat(setCookie(response, "refresh_token"))
                .as("이 브라우저에 남은 다른 회원의 로그인은 지운다")
                .contains("Max-Age=0");
        assertThat(socialAccountRepository.findByProviderAndProviderUserId(
                        com.haruisland.auth.domain.SocialProvider.GOOGLE, sub))
                .isEmpty();
    }

    @Test
    @DisplayName("같은 이메일의 자체 가입 회원이 있어도 합치지 않고 가입으로 보낸다 (sub로만 찾음)")
    void doesNotMergeByEmail() throws Exception {
        int n = SEQ.incrementAndGet();
        String email = "same" + n + "@example.com";
        createdUserIds.add(userRepository
                .saveAndFlush(User.signUpWithEmail(email, HASH, "같은메일" + n))
                .getId());

        MockHttpServletResponse response = succeed(uniqueSub(), email, OAuthMode.LOGIN);

        assertThat(response.getRedirectedUrl()).isEqualTo(FRONT + "/oauth/nickname");
    }

    @Test
    @DisplayName("연결된 회원이면 Refresh 쿠키를 주고 /oauth/callback으로 보낸다. 주소에 토큰을 붙이지 않는다")
    void linkedAccountLogsIn() throws Exception {
        User user = linkedUser();
        String sub = subOf(user);

        MockHttpServletResponse response = succeed(sub, null, OAuthMode.LOGIN);

        assertThat(response.getRedirectedUrl()).isEqualTo(FRONT + "/oauth/callback");
        assertThat(setCookie(response, "refresh_token")).contains("Path=/api/auth;", "HttpOnly");
        assertThat(setCookie(response, "oauth_signup")).as("남은 가입 티켓 쿠키는 지운다").contains("Max-Age=0");
        assertThat(redisTemplate.hasKey("refresh:" + user.getId())).isTrue();
    }

    @Test
    @DisplayName("정지된 회원이면 로그인시키지 않고 /login?error=ACCOUNT_SUSPENDED로 보낸다")
    void suspendedAccount() throws Exception {
        User user = linkedUser();
        // 기한 없는 정지. 테스트 시계와 상관없이 정지 중이다.
        jdbcTemplate.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", user.getId());

        MockHttpServletResponse response = succeed(subOf(user), null, OAuthMode.LOGIN);

        assertThat(response.getRedirectedUrl()).isEqualTo(FRONT + "/login?error=ACCOUNT_SUSPENDED");
        assertThat(setCookieOrNull(response, "refresh_token")).isNull();
        assertThat(redisTemplate.hasKey("refresh:" + user.getId())).isFalse();
    }

    @Test
    @DisplayName("인가 요청에서 용도를 꺼내지 못했으면 OAUTH_FAILED")
    void missingModeFails() throws Exception {
        MockHttpServletResponse response = succeed(uniqueSub(), null, null);

        assertThat(response.getRedirectedUrl()).isEqualTo(FRONT + "/login?error=OAUTH_FAILED");
    }

    // ---------------------------------------------------------------- 도우미

    private MockHttpServletResponse succeed(String sub, String email, OAuthMode mode) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (mode != null) {
            request.setAttribute(RedisAuthorizationRequestRepository.MODE_ATTRIBUTE, mode);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        OidcIdToken.Builder token = OidcIdToken.withTokenValue("id-token")
                .subject(sub)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60));
        if (email != null) {
            token.claim("email", email);
        }
        var authentication =
                new OAuth2AuthenticationToken(new DefaultOidcUser(List.of(), token.build()), List.of(), "google");
        successHandler.onAuthenticationSuccess(request, response, authentication);
        return response;
    }

    private User linkedUser() {
        int n = SEQ.incrementAndGet();
        User user = userRepository.saveAndFlush(User.signUpWithGoogle("구글로그인" + n));
        createdUserIds.add(user.getId());
        socialAccountRepository.saveAndFlush(
                SocialAccount.google(user.getId(), new GoogleIdentity("google-login-test-" + n, null)));
        return user;
    }

    private String subOf(User user) {
        return jdbcTemplate.queryForObject(
                "SELECT provider_user_id FROM social_accounts WHERE user_id = ?", String.class, user.getId());
    }

    private static String uniqueSub() {
        return "google-login-test-new-" + SEQ.incrementAndGet();
    }

    private static String decode(String value) {
        return java.net.URLDecoder.decode(value, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String setCookie(MvcResult result, String name) {
        return setCookie(result.getResponse(), name);
    }

    private static String setCookie(MockHttpServletResponse response, String name) {
        String cookie = setCookieOrNull(response, name);
        assertThat(cookie).as(name + " 쿠키").isNotNull();
        return cookie;
    }

    private static String setCookieOrNull(MockHttpServletResponse response, String name) {
        return response.getHeaders(HttpHeaders.SET_COOKIE).stream()
                .filter(c -> c.startsWith(name + "="))
                .findFirst()
                .orElse(null);
    }

    private static String cookieValue(String setCookie) {
        return setCookie.substring(setCookie.indexOf('=') + 1, setCookie.indexOf(';'));
    }

    private static RequestPostProcessor remoteAddr(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
