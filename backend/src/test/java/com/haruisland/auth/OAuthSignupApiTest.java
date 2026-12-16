package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.GoogleIdentity;
import com.haruisland.auth.domain.SocialAccount;
import com.haruisland.auth.domain.SocialProvider;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.repository.OAuthSignupTicketStore;
import com.haruisland.auth.repository.SocialAccountRepository;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.chat.service.BannedWordFilter;
import com.haruisland.support.IntegrationTest;
import com.haruisland.support.TestBannedWords;
import com.haruisland.support.TestUsers;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.ObjectMapper;

/**
 * 구글 첫 로그인 뒤 닉네임을 받아 가입 (specs/auth.md "구글 가입").
 *
 * <p>가입 티켓은 구글을 거치지 않고 티켓 저장소에 직접 만든다. 가입은 실제로 커밋되므로 테스트마다 다른 sub·닉네임을 쓰고, IP 호출 제한(1분
 * 20회)에 서로 걸리지 않게 요청마다 다른 IP로 보낸다.
 */
@IntegrationTest
class OAuthSignupApiTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String ORIGIN = "http://localhost:5173";

    /** 다른 테스트 클래스와 겹치지 않는 닉네임 앞 글자. */
    private static final String NICKNAME_PREFIX = "구가";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    OAuthSignupTicketStore ticketStore;

    @Autowired
    UserRepository userRepository;

    @Autowired
    SocialAccountRepository socialAccountRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    BannedWordFilter bannedWordFilter;

    /** 이 테스트는 실제로 커밋하므로, 만든 회원(닉네임 앞 글자로 찾음)과 섬·지갑·구글 계정을 지운다. */
    @AfterEach
    void cleanUp() {
        TestUsers.delete(jdbcTemplate, redisTemplate, TestUsers.idsByNicknamePrefix(jdbcTemplate, NICKNAME_PREFIX));
    }

    @Test
    @DisplayName("가입하면 201로 로그인 응답과 Refresh 쿠키를 주고 티켓 쿠키를 지운다. 회원은 이메일·비밀번호 없이, 구글 계정·지갑과 함께 만든다")
    void signUp() throws Exception {
        String sub = uniqueSub();
        String ticket = ticketStore.save(new GoogleIdentity(sub, "g@example.com"));
        String nickname = uniqueNickname();

        MvcResult result = mockMvc.perform(signUp(ticket, nickname))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.accessTokenExpiresAt").isString())
                .andReturn();

        List<String> cookies = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(cookies).anyMatch(c -> c.startsWith("refresh_token=") && c.contains("Path=/api/auth;"));
        assertThat(cookies)
                .anyMatch(c -> c.startsWith("oauth_signup=;")
                        && c.contains("Path=/api/auth/oauth")
                        && c.contains("Max-Age=0"));

        User user = userRepository.findByNickname(nickname).orElseThrow();
        assertThat(user.getEmail()).isNull();
        assertThat(user.hasPassword()).isFalse();
        SocialAccount account = socialAccountRepository
                .findByProviderAndProviderUserId(SocialProvider.GOOGLE, sub)
                .orElseThrow();
        assertThat(account.getUserId()).isEqualTo(user.getId());
        assertThat(account.getEmail()).isEqualTo("g@example.com");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT balance FROM wallets WHERE user_id = ?", Long.class, user.getId()))
                .as("가입 이벤트로 지갑이 생긴다")
                .isZero();
        assertThat(ticketStore.find(ticket)).as("티켓은 한 번 쓰면 지운다").isEmpty();

        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessTokenOf(result)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value(nickname))
                .andExpect(jsonPath("$.hasPassword").value(false))
                .andExpect(jsonPath("$.googleConnected").value(true));
    }

    @Test
    @DisplayName("티켓 쿠키가 없거나 없는 티켓이면 401 OAUTH_SIGNUP_EXPIRED")
    void rejectsMissingTicket() throws Exception {
        mockMvc.perform(post("/api/auth/oauth/signup")
                        .header(HttpHeaders.ORIGIN, ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(uniqueNickname()))
                        .with(remoteAddr()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("OAUTH_SIGNUP_EXPIRED"));

        mockMvc.perform(signUp("없는-티켓", uniqueNickname()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("OAUTH_SIGNUP_EXPIRED"));
    }

    @Test
    @DisplayName("티켓이 만료된 401 응답은 쓸 수 없는 티켓 쿠키도 지운다")
    void expiredTicketClearsCookie() throws Exception {
        MvcResult result = mockMvc.perform(signUp("만료된-티켓", uniqueNickname()))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anyMatch(c -> c.startsWith("oauth_signup=;") && c.contains("Max-Age=0"));
    }

    @Test
    @DisplayName("Origin이 없으면 403 INVALID_ORIGIN이고 회원을 만들지 않는다 (티켓은 그대로)")
    void rejectsMissingOrigin() throws Exception {
        String ticket = ticketStore.save(new GoogleIdentity(uniqueSub(), null));
        String nickname = uniqueNickname();

        mockMvc.perform(post("/api/auth/oauth/signup")
                        .cookie(new Cookie("oauth_signup", ticket))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(nickname))
                        .with(remoteAddr()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_ORIGIN"));

        assertThat(userRepository.existsByNickname(nickname)).isFalse();
        assertThat(ticketStore.find(ticket)).isPresent();
    }

    @Test
    @DisplayName("닉네임 형식이 틀리면 400, 이미 쓰는 닉네임이면 409. 티켓은 남아 있어 다른 닉네임으로 다시 가입할 수 있다")
    void keepsTicketOnNicknameError() throws Exception {
        String ticket = ticketStore.save(new GoogleIdentity(uniqueSub(), null));
        String taken = NICKNAME_PREFIX + "Up" + SEQ.incrementAndGet(); // 영문이 있어야 대소문자를 무시하는지 확인된다
        userRepository.saveAndFlush(User.signUpWithGoogle(taken));

        mockMvc.perform(signUp(ticket, "하루 섬!"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("nickname"));
        mockMvc.perform(signUp(ticket, taken.toLowerCase()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NICKNAME"));

        mockMvc.perform(signUp(ticket, uniqueNickname())).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("금칙어가 든 닉네임은 400이고 회원을 만들지 않는다. 티켓은 남아 있어 다른 닉네임으로 다시 가입할 수 있다")
    void rejectsNicknameWithBannedWord() throws Exception {
        String ticket = ticketStore.save(new GoogleIdentity(uniqueSub(), null));

        TestBannedWords.with(
                jdbcTemplate,
                bannedWordFilter,
                "nogood",
                () -> mockMvc.perform(signUp(ticket, NICKNAME_PREFIX + "NoGood"))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                        .andExpect(jsonPath("$.fieldErrors[0].field").value("nickname"))
                        .andExpect(jsonPath("$.fieldErrors[0].message").value("닉네임에 쓸 수 없는 말이 들어 있습니다")));
        assertThat(userRepository.existsByNickname(NICKNAME_PREFIX + "NoGood")).isFalse();

        mockMvc.perform(signUp(ticket, uniqueNickname())).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("그 구글 계정으로 이미 가입돼 있으면 새로 만들지 않고 그 회원으로 로그인시킨다 (닉네임은 쓰지 않음)")
    void logsInAlreadyLinkedAccount() throws Exception {
        String sub = uniqueSub();
        String first = uniqueNickname();
        mockMvc.perform(signUp(ticketStore.save(new GoogleIdentity(sub, null)), first))
                .andExpect(status().isCreated());

        String second = uniqueNickname();
        MvcResult result = mockMvc.perform(signUp(ticketStore.save(new GoogleIdentity(sub, null)), second))
                .andExpect(status().isCreated())
                .andReturn();

        assertThat(userRepository.existsByNickname(second)).isFalse();
        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessTokenOf(result)))
                .andExpect(jsonPath("$.nickname").value(first));
    }

    @Test
    @DisplayName("같은 구글 계정의 가입이 동시에 여러 번 들어와도(두 탭) 회원은 하나만 생기고, 모두 그 회원으로 로그인된다 (구글 계정 unique 제약)")
    void concurrentSignUpsCreateOneUser() throws Exception {
        concurrentSignUps(List.of(uniqueNickname(), uniqueNickname(), uniqueNickname(), uniqueNickname()));
    }

    @Test
    @DisplayName("같은 구글 계정·같은 닉네임의 가입이 동시에 들어와도 닉네임 중복이 아니라 먼저 가입된 회원으로 로그인된다 (닉네임 unique 제약)")
    void concurrentSignUpsWithSameNicknameLogInToWinner() throws Exception {
        String nickname = uniqueNickname();
        concurrentSignUps(List.of(nickname, nickname, nickname, nickname));
    }

    @Test
    @DisplayName("이미 연결된 회원이 정지 중이면 403 ACCOUNT_SUSPENDED이고 티켓은 남는다")
    void suspendedLinkedUser() throws Exception {
        String sub = uniqueSub();
        User user = userRepository.saveAndFlush(User.signUpWithGoogle(uniqueNickname()));
        socialAccountRepository.saveAndFlush(SocialAccount.google(user.getId(), new GoogleIdentity(sub, null)));
        // 기한 없는 정지. 테스트 시계와 상관없이 정지 중이다.
        jdbcTemplate.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", user.getId());
        String ticket = ticketStore.save(new GoogleIdentity(sub, null));

        mockMvc.perform(signUp(ticket, uniqueNickname()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));

        assertThat(ticketStore.find(ticket)).isPresent();
        assertThat(redisTemplate.hasKey("refresh:" + user.getId())).isFalse();
    }

    @Test
    @DisplayName("입력값 오류는 Origin·티켓 확인보다 먼저 400으로 답한다")
    void inputErrorComesFirst() throws Exception {
        mockMvc.perform(post("/api/auth/oauth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("하루 섬!"))
                        .with(remoteAddr()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("한 IP에서 1분에 20번 넘게 부르면 429. 입력값이 틀린 요청도 센다")
    void limitsPerIp() throws Exception {
        String ip = nextIp();
        for (int i = 0; i < 20; i++) {
            mockMvc.perform(post("/api/auth/oauth/signup")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}")
                            .with(remoteAddr(ip)))
                    .andExpect(status().isBadRequest());
        }

        mockMvc.perform(post("/api/auth/oauth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(remoteAddr(ip)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
    }

    /**
     * 같은 구글 계정으로 요청마다 따로 만든 티켓을 동시에 보낸다. 티켓이 다르므로 401 없이 모두 가입 처리까지 가고, 늦은 요청은 경합에서 져서 먼저
     * 가입된 회원으로 로그인해야 한다.
     */
    private void concurrentSignUps(List<String> nicknames) throws Exception {
        String sub = uniqueSub();
        ExecutorService executor = Executors.newFixedThreadPool(nicknames.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        try {
            for (String nickname : nicknames) {
                String ticket = ticketStore.save(new GoogleIdentity(sub, null));
                futures.add(executor.submit(() -> {
                    start.await();
                    return mockMvc.perform(signUp(ticket, nickname)).andReturn();
                }));
            }
            start.countDown();
            List<Long> loggedInUserIds = new ArrayList<>();
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(30, TimeUnit.SECONDS);
                assertThat(result.getResponse().getStatus())
                        .as(result.getResponse().getContentAsString())
                        .isEqualTo(201);
                loggedInUserIds.add(objectMapper
                        .readTree(mockMvc.perform(get("/api/me")
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessTokenOf(result)))
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                        .get("id")
                        .asLong());
            }
            assertThat(loggedInUserIds)
                    .as("모두 같은 회원")
                    .hasSize(nicknames.size())
                    .containsOnly(loggedInUserIds.getFirst());
        } finally {
            executor.shutdownNow();
        }

        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM social_accounts WHERE provider_user_id = ?", Long.class, sub))
                .isEqualTo(1);
        assertThat(nicknames.stream().distinct().filter(userRepository::existsByNickname))
                .as("취소된 가입의 회원은 남지 않는다")
                .hasSize(1);
    }

    // ---------------------------------------------------------------- 도우미

    private MockHttpServletRequestBuilder signUp(String ticket, String nickname) {
        return post("/api/auth/oauth/signup")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .cookie(new Cookie("oauth_signup", ticket))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(nickname))
                .with(remoteAddr());
    }

    private String body(String nickname) {
        return objectMapper.writeValueAsString(Map.of("nickname", nickname));
    }

    private String accessTokenOf(MvcResult result) throws Exception {
        return objectMapper
                .readTree(result.getResponse().getContentAsString())
                .get("accessToken")
                .asString();
    }

    private static String uniqueSub() {
        return "oauth-signup-test-" + SEQ.incrementAndGet();
    }

    /** 2~12자. */
    private static String uniqueNickname() {
        return NICKNAME_PREFIX + SEQ.incrementAndGet();
    }

    /** 요청마다 다른 IP (호출 제한에 서로 걸리지 않게). */
    private static RequestPostProcessor remoteAddr() {
        return remoteAddr(nextIp());
    }

    private static String nextIp() {
        int n = SEQ.incrementAndGet();
        return "198.51." + (n / 250) + "." + (n % 250 + 1);
    }

    private static RequestPostProcessor remoteAddr(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
