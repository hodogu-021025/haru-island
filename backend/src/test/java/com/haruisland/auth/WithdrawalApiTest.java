package com.haruisland.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.User;
import com.haruisland.auth.domain.UserStatus;
import com.haruisland.auth.repository.RefreshTokenStore;
import com.haruisland.auth.repository.UserRepository;
import com.haruisland.auth.service.TokenIssuer;
import com.haruisland.auth.service.WithdrawalProcessor;
import com.haruisland.common.security.JwtProperties;
import com.haruisland.common.security.Role;
import com.haruisland.common.security.SecurityRedisKeys;
import com.haruisland.common.websocket.WsCloseReason;
import com.haruisland.support.IntegrationTest;
import com.haruisland.world.WorldFacade;
import com.haruisland.world.service.StompSessionRegistry;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * 회원 탈퇴 API (specs/auth.md "회원 탈퇴"). 가입부터 실제 API로 해서 내 섬과 지갑이 함께 만들어진 회원으로 확인한다.
 *
 * <p>실시간 연결은 이 테스트의 관심사가 아니라서 {@link WorldFacade}만 가짜로 바꾸고, 연결을 끊으라고 불렀는지만 본다.
 */
@IntegrationTest
class WithdrawalApiTest {

    private static final AtomicInteger SEQ = new AtomicInteger();
    private static final String PASSWORD = "password1!";
    private static final String ORIGIN = "http://localhost:5173";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    RefreshTokenStore refreshTokenStore;

    @Autowired
    TokenIssuer tokenIssuer;

    @Autowired
    WithdrawalProcessor withdrawalProcessor;

    @Autowired
    JwtProperties jwtProperties;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    StringRedisTemplate redisTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    ObjectMapper objectMapper;

    @MockitoBean
    WorldFacade worldFacade;

    /** 섬에서 빠진 사람의 연결을 정리하는 실시간 쪽 처리가 언제 불렸는지 본다 (진짜 동작은 그대로). */
    @MockitoSpyBean
    StompSessionRegistry sessionRegistry;

    /** 이 테스트가 만든 회원. 실제로 커밋하므로 끝나면 지운다. 탈퇴한 회원도 행이 남아 있어 함께 지운다. */
    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : createdUserIds) {
            // 회원을 가리키는 행부터 지운다. 섬을 지우면 그 섬의 소속·일정·채팅은 ON DELETE CASCADE로 함께 지워진다.
            for (String sql : List.of(
                    "DELETE FROM chat_messages WHERE sender_id = ?",
                    "DELETE FROM schedules WHERE author_id = ?",
                    "DELETE FROM daily_records WHERE user_id = ?",
                    "DELETE FROM user_items WHERE user_id = ?",
                    "DELETE FROM currency_ledger WHERE user_id = ?",
                    "DELETE FROM payments WHERE user_id = ?",
                    "DELETE FROM social_accounts WHERE user_id = ?",
                    "DELETE FROM wallets WHERE user_id = ?",
                    "DELETE FROM island_members WHERE user_id = ?",
                    "DELETE FROM islands WHERE owner_id = ?",
                    "DELETE FROM users WHERE id = ?")) {
                jdbcTemplate.update(sql, id);
            }
            redisTemplate.delete(List.of(RefreshTokenStore.key(id), SecurityRedisKeys.tokenRevokedBefore(id)));
        }
        createdUserIds.clear();
    }

    // ---------------------------------------------------------------- 미리보기

    @Test
    @DisplayName("미리보기는 내 섬 이름, 나를 뺀 섬원 수, 재화 잔액을 준다")
    void preview() throws Exception {
        Member owner = signUpAndLogin();
        Member friend = signUpAndLogin();
        join(owner.islandId(), friend.id());
        jdbcTemplate.update("UPDATE wallets SET balance = 120 WHERE user_id = ?", owner.id());

        mockMvc.perform(get("/api/me/withdrawal-preview").header(HttpHeaders.AUTHORIZATION, owner.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.islandName").value(owner.nickname() + "의 섬"))
                .andExpect(jsonPath("$.islandMemberCount").value(1))
                .andExpect(jsonPath("$.balance").value(120));
    }

    // ---------------------------------------------------------------- 탈퇴

    @Test
    @DisplayName("섬장이 탈퇴하면 내 섬과 그 섬의 일정·채팅, 지갑·아이템·하루 기록·구글 연결이 지워지고, 결제 기록과 회원 행은 익명으로 남는다")
    void ownerWithdraws() throws Exception {
        Member owner = signUpAndLogin();
        Member friend = signUpAndLogin();
        join(owner.islandId(), friend.id());
        insertSchedule(owner.islandId(), friend.id());
        insertChat(owner.islandId(), owner.id());
        insertOwnedItemAndLedger(owner.id());
        insertPayment(owner.id());
        insertDailyRecord(owner.id());
        insertGoogleAccount(owner.id());

        withdraw(owner, PASSWORD)
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")))
                // 쿠키는 경로까지 같아야 지워진다. 탈퇴 API의 경로가 아니라 Refresh 쿠키의 경로여야 한다.
                .andExpect(header().string(
                                HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Path=/api/auth")));

        assertThat(count("SELECT count(*) FROM islands WHERE id = ?", owner.islandId()))
                .isZero();
        assertThat(count("SELECT count(*) FROM island_members WHERE island_id = ?", owner.islandId()))
                .isZero();
        assertThat(count("SELECT count(*) FROM schedules WHERE island_id = ?", owner.islandId()))
                .isZero();
        assertThat(count("SELECT count(*) FROM chat_messages WHERE island_id = ?", owner.islandId()))
                .isZero();
        assertThat(count("SELECT count(*) FROM wallets WHERE user_id = ?", owner.id()))
                .isZero();
        assertThat(count("SELECT count(*) FROM user_items WHERE user_id = ?", owner.id()))
                .isZero();
        assertThat(count("SELECT count(*) FROM daily_records WHERE user_id = ?", owner.id()))
                .isZero();
        assertThat(count("SELECT count(*) FROM social_accounts WHERE user_id = ?", owner.id()))
                .isZero();
        // 결제 기록은 지우지 않는다. 회원 행이 익명이라 누구의 결제인지는 알 수 없다.
        assertThat(count("SELECT count(*) FROM payments WHERE user_id = ?", owner.id()))
                .isEqualTo(1);
        // 재화 내역은 추가만 하는 기록이라 남는다 (specs/shop.md).
        assertThat(count("SELECT count(*) FROM currency_ledger WHERE user_id = ?", owner.id()))
                .isEqualTo(1);
        // 섬원은 자기 섬만 남아 "혼자" 상태로 돌아간다.
        assertThat(count("SELECT count(*) FROM island_members WHERE user_id = ?", friend.id()))
                .isEqualTo(1);

        User withdrawn = userRepository.findById(owner.id()).orElseThrow();
        assertThat(withdrawn.getStatus()).isEqualTo(UserStatus.WITHDRAWN);
        assertThat(withdrawn.getEmail()).isNull();
        assertThat(withdrawn.getNickname()).isNull();
        assertThat(withdrawn.hasPassword()).isFalse();
        assertThat(withdrawn.getWithdrawnAt()).isNotNull();
        assertThat(withdrawn.displayName()).isEqualTo("탈퇴한 사용자");
    }

    @Test
    @DisplayName("섬원이 탈퇴하면 들어가 있던 섬에서 나가고, 그 섬에 남긴 일정과 채팅은 그대로 남는다")
    void memberWithdraws() throws Exception {
        Member owner = signUpAndLogin();
        Member member = signUpAndLogin();
        join(owner.islandId(), member.id());
        insertSchedule(owner.islandId(), member.id());
        insertChat(owner.islandId(), member.id());

        withdraw(member, PASSWORD).andExpect(status().isNoContent());

        assertThat(count("SELECT count(*) FROM island_members WHERE user_id = ?", member.id()))
                .isZero();
        assertThat(count("SELECT count(*) FROM islands WHERE id = ?", member.islandId()))
                .isZero();
        assertThat(count("SELECT count(*) FROM islands WHERE id = ?", owner.islandId()))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM schedules WHERE author_id = ?", member.id()))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM chat_messages WHERE sender_id = ?", member.id()))
                .isEqualTo(1);
        // 남은 일정·채팅의 작성자 이름은 이것으로 보여 준다 (specs/users.md).
        assertThat(userRepository.findById(member.id()).orElseThrow().displayName())
                .isEqualTo(User.WITHDRAWN_DISPLAY_NAME);
    }

    @Test
    @DisplayName("탈퇴가 커밋되면 남은 Access Token을 막는 표시를 먼저 쓰고, 로그인 기록을 지우고, 연결을 4005로 끊는다")
    void logsOutAfterCommit() throws Exception {
        Member member = signUpAndLogin();
        String revokedKey = SecurityRedisKeys.tokenRevokedBefore(member.id());
        AtomicBoolean markedBeforeDisconnect = new AtomicBoolean();
        doAnswer(invocation -> {
                    markedBeforeDisconnect.set(redisTemplate.hasKey(revokedKey));
                    return null;
                })
                .when(worldFacade)
                .disconnect(member.id(), WsCloseReason.LOGGED_OUT);
        long before = Instant.now().getEpochSecond();

        withdraw(member, PASSWORD).andExpect(status().isNoContent());

        // 연결이 닫히자마자 남은 토큰으로 다시 연결하지 못하게, 끊기 전에 표시가 있어야 한다.
        assertThat(markedBeforeDisconnect).isTrue();
        long ttl = jwtProperties.accessTokenTtl().toSeconds();
        assertThat(Long.parseLong(redisTemplate.opsForValue().get(revokedKey))).isGreaterThanOrEqualTo(before + ttl);
        assertThat(redisTemplate.getExpire(revokedKey, TimeUnit.SECONDS)).isBetween(ttl, 2 * ttl);
        assertThat(refreshTokenStore.currentFamilyId(member.id())).isNull();
        verify(worldFacade).disconnect(member.id(), WsCloseReason.LOGGED_OUT);

        // 내 섬 목록은 회원 상태를 따로 보지 않는 API라, 401이면 필터가 토큰을 막은 것이다.
        mockMvc.perform(get("/api/islands/me").header(HttpHeaders.AUTHORIZATION, member.bearer()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCESS_TOKEN_INVALID"));
        mockMvc.perform(post("/api/auth/refresh")
                        .header(HttpHeaders.ORIGIN, ORIGIN)
                        .cookie(new Cookie("refresh_token", member.refreshToken())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_INVALID"));
    }

    @Test
    @DisplayName("탈퇴와 겹친 로그인이 탈퇴 직후에 발급한 토큰도 막는다")
    void blocksTokenIssuedRightAfterWithdrawal() throws Exception {
        Member member = signUpAndLogin();
        withdraw(member, PASSWORD).andExpect(status().isNoContent());

        // 탈퇴가 커밋되기 전의 회원을 읽은 로그인이, 커밋 뒤에 토큰을 발급한 경우
        String racedBearer = "Bearer "
                + tokenIssuer
                        .issueAccessToken(member.id(), Role.USER, "family-raced")
                        .value();

        mockMvc.perform(get("/api/islands/me").header(HttpHeaders.AUTHORIZATION, racedBearer))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCESS_TOKEN_INVALID"));
    }

    @Test
    @DisplayName("남의 섬에 들어가 있던 회원이 탈퇴하면, 섬에서 빠진 것으로 연결을 닫기(4006) 전에 강제 로그아웃(4005)부터 한다")
    void logsOutBeforeIslandRemovalIsHandled() throws Exception {
        Member owner = signUpAndLogin();
        Member member = signUpAndLogin();
        join(owner.islandId(), member.id());

        withdraw(member, PASSWORD).andExpect(status().isNoContent());

        InOrder order = inOrder(worldFacade, sessionRegistry);
        order.verify(worldFacade).disconnect(member.id(), WsCloseReason.LOGGED_OUT);
        order.verify(sessionRegistry).revokeIslandAccess(member.id(), owner.islandId());
    }

    @Test
    @DisplayName("탈퇴한 이메일로는 로그인할 수 없고, 같은 이메일과 닉네임으로 다시 가입할 수 있다")
    void canSignUpAgain() throws Exception {
        Member member = signUpAndLogin();
        withdraw(member, PASSWORD).andExpect(status().isNoContent());

        login(member.email())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("LOGIN_FAILED"));

        signUp(member.email(), member.nickname()).andExpect(status().isCreated());
        Long newId = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, member.email());
        createdUserIds.add(newId);
        assertThat(newId).isNotEqualTo(member.id());
    }

    // ---------------------------------------------------------------- 막는 경우

    @Test
    @DisplayName("비밀번호가 틀리거나 없으면 400 REAUTH_FAILED이고 아무것도 지우지 않는다")
    void wrongPassword() throws Exception {
        Member member = signUpAndLogin();

        withdraw(member, "wrong-password")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        withdraw(member, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));

        assertStillMember(member);
    }

    @Test
    @DisplayName("본인 확인 실패는 로그인 실패와 같은 횟수로 세서, 5번 틀리면 맞는 비밀번호도 로그인도 429다")
    void failuresShareTheLoginLimit() throws Exception {
        Member member = signUpAndLogin();
        String ip = nextIp();

        for (int i = 0; i < 5; i++) {
            withdraw(member, "wrong-password", ip).andExpect(status().isBadRequest());
        }

        withdraw(member, PASSWORD, ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        login(member.email(), ip).andExpect(status().isTooManyRequests());
        assertStillMember(member);
    }

    @Test
    @DisplayName("관리자 계정은 409 ADMIN_WITHDRAWAL_FORBIDDEN이다")
    void adminCannotWithdraw() throws Exception {
        Member admin = signUpAndLogin();
        jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", admin.id());

        withdraw(admin, PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ADMIN_WITHDRAWAL_FORBIDDEN"));

        assertStillMember(admin);
    }

    @Test
    @DisplayName("구글로만 가입한 회원은 비밀번호로 확인할 수 없어 400 REAUTH_FAILED이다")
    void googleOnlyMemberNeedsGoogleReauth() throws Exception {
        long id = userRepository
                .saveAndFlush(User.signUpWithGoogle("탈퇴구글" + SEQ.incrementAndGet()))
                .getId();
        createdUserIds.add(id);
        String bearer = "Bearer "
                + tokenIssuer.issueAccessToken(id, Role.USER, "family-google").value();

        mockMvc.perform(withdrawal(bearer, PASSWORD, nextIp()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));

        assertThat(userRepository.findById(id).orElseThrow().getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("Origin이 없으면 403 INVALID_ORIGIN이다")
    void requiresOrigin() throws Exception {
        Member member = signUpAndLogin();

        mockMvc.perform(post("/api/me/withdrawal")
                        .header(HttpHeaders.AUTHORIZATION, member.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("password", PASSWORD))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_ORIGIN"));

        assertStillMember(member);
    }

    @Test
    @DisplayName("잠근 뒤 다시 보니 정지된 회원이면 403이고, 앞에서 지운 것까지 롤백되며 로그아웃도 일어나지 않는다")
    void rollsBackWhenSuspendedMeanwhile() throws Exception {
        Member member = signUpAndLogin();
        insertDailyRecord(member.id());
        // 정지 표시(Redis) 없이 DB만 정지 상태: 필터는 통과하고, 탈퇴 처리가 회원을 잠근 뒤에야 정지를 본다.
        jdbcTemplate.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", member.id());

        withdraw(member, PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));

        assertThat(count("SELECT count(*) FROM islands WHERE id = ?", member.islandId()))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM wallets WHERE user_id = ?", member.id()))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM daily_records WHERE user_id = ?", member.id()))
                .isEqualTo(1);
        assertThat(userRepository.findById(member.id()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.SUSPENDED);
        assertThat(redisTemplate.hasKey(SecurityRedisKeys.tokenRevokedBefore(member.id())))
                .isFalse();
        assertThat(refreshTokenStore.currentFamilyId(member.id())).isNotNull();
        verify(worldFacade, never()).disconnect(anyLong(), any());
    }

    @Test
    @DisplayName("이미 탈퇴한 회원을 다시 탈퇴시켜도 아무 일도 일어나지 않는다 (탈퇴 요청이 겹친 경우)")
    void withdrawingTwiceDoesNothing() throws Exception {
        Member member = signUpAndLogin();
        withdraw(member, PASSWORD).andExpect(status().isNoContent());

        withdrawalProcessor.withdraw(member.id());

        verify(worldFacade, times(1)).disconnect(member.id(), WsCloseReason.LOGGED_OUT);
    }

    // ---------------------------------------------------------------- 동시 처리

    @Test
    @DisplayName("진행 중인 구매(지갑을 잠그고 보유 아이템을 넣음)와 겹쳐도 서로를 기다리지 않고, 구매가 끝난 뒤 탈퇴가 그 아이템까지 지운다")
    void doesNotDeadlockWithPurchase() throws Exception {
        Member member = signUpAndLogin();
        Long itemId = jdbcTemplate.queryForObject("SELECT min(id) FROM items", Long.class);

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<MvcResult> withdrawal = transactionTemplate.execute(status -> {
                // 구매가 하는 순서 그대로: 지갑을 먼저 잠근다.
                jdbcTemplate.queryForObject(
                        "SELECT balance FROM wallets WHERE user_id = ? FOR UPDATE", Long.class, member.id());
                Future<MvcResult> started =
                        executor.submit(() -> withdraw(member, PASSWORD).andReturn());
                awaitBlockedOnLock();
                // 탈퇴가 회원 행을 먼저 잠그고 지갑을 기다리는 순서라면, 회원 행을 확인하는 이 INSERT가 탈퇴를 기다려 둘이 서로를 기다린다.
                jdbcTemplate.update(
                        "INSERT INTO user_items (user_id, item_id, created_at, updated_at) VALUES (?, ?, now(), now())",
                        member.id(),
                        itemId);
                return started;
            });

            assertThat(withdrawal.get(10, TimeUnit.SECONDS).getResponse().getStatus())
                    .isEqualTo(204);
        }
        assertThat(count("SELECT count(*) FROM user_items WHERE user_id = ?", member.id()))
                .isZero();
        assertThat(count("SELECT count(*) FROM wallets WHERE user_id = ?", member.id()))
                .isZero();
    }

    // ---------------------------------------------------------------- 도우미

    /** 가입한 회원과 로그인해서 받은 토큰. */
    private record Member(long id, String email, String nickname, long islandId, String bearer, String refreshToken) {}

    private Member signUpAndLogin() throws Exception {
        int n = SEQ.incrementAndGet();
        String email = "withdraw" + n + "-" + System.nanoTime() + "@example.com";
        String nickname = "탈퇴" + n + "x" + (System.nanoTime() % 100000);
        signUp(email, nickname).andExpect(status().isCreated());
        long id = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        createdUserIds.add(id);
        long islandId = jdbcTemplate.queryForObject("SELECT id FROM islands WHERE owner_id = ?", Long.class, id);

        MvcResult loggedIn = login(email).andExpect(status().isOk()).andReturn();
        String accessToken = objectMapper
                .readTree(loggedIn.getResponse().getContentAsString())
                .get("accessToken")
                .asString();
        String refreshToken = loggedIn.getResponse().getCookie("refresh_token").getValue();
        return new Member(id, email, nickname, islandId, "Bearer " + accessToken, refreshToken);
    }

    private ResultActions signUp(String email, String nickname) throws Exception {
        String body =
                objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD, "nickname", nickname));
        return mockMvc.perform(fromIp(
                post("/api/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body), nextIp()));
    }

    private ResultActions login(String email) throws Exception {
        return login(email, nextIp());
    }

    private ResultActions login(String email, String ip) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD));
        return mockMvc.perform(fromIp(
                post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body), ip));
    }

    private ResultActions withdraw(Member member, String password) throws Exception {
        return withdraw(member, password, nextIp());
    }

    private ResultActions withdraw(Member member, String password, String ip) throws Exception {
        return mockMvc.perform(withdrawal(member.bearer(), password, ip));
    }

    private MockHttpServletRequestBuilder withdrawal(String bearer, String password, String ip) {
        Map<String, String> body = new HashMap<>();
        body.put("password", password);
        return fromIp(
                post("/api/me/withdrawal")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .header(HttpHeaders.ORIGIN, ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)),
                ip);
    }

    /** 호출 횟수 제한이 IP마다 따로 세도록 요청마다 다른 주소를 쓴다. */
    private static String nextIp() {
        int n = SEQ.incrementAndGet();
        return "10.7." + (n / 250) + "." + (n % 250 + 1);
    }

    private static MockHttpServletRequestBuilder fromIp(MockHttpServletRequestBuilder request, String ip) {
        return request.with(servletRequest -> {
            servletRequest.setRemoteAddr(ip);
            return servletRequest;
        });
    }

    /**
     * 다른 연결이 행 잠금을 기다리기 시작할 때까지 기다린다 (탈퇴가 지갑 잠금에 걸린 순간). 이 테스트가 잡고 있는 잠금은 지갑 행 하나뿐이라,
     * 기다리는 잠금이 있으면 그것이 탈퇴다. 테스트를 한 번에 하나씩 돌린다는 전제다.
     */
    private void awaitBlockedOnLock() {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            Long waiting = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM pg_locks WHERE NOT granted AND locktype = 'transactionid'", Long.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalStateException("탈퇴가 지갑 잠금을 기다리지 않음");
    }

    private void assertStillMember(Member member) {
        assertThat(userRepository.findById(member.id()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.ACTIVE);
        assertThat(count("SELECT count(*) FROM islands WHERE id = ?", member.islandId()))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM wallets WHERE user_id = ?", member.id()))
                .isEqualTo(1);
        assertThat(refreshTokenStore.currentFamilyId(member.id())).isNotNull();
    }

    private long count(String sql, long id) {
        return jdbcTemplate.queryForObject(sql, Long.class, id);
    }

    private void join(long islandId, long userId) {
        jdbcTemplate.update(
                "INSERT INTO island_members (island_id, user_id, role, created_at, updated_at)"
                        + " VALUES (?, ?, 'MEMBER', now(), now())",
                islandId,
                userId);
    }

    private void insertSchedule(long islandId, long authorId) {
        jdbcTemplate.update(
                "INSERT INTO schedules (island_id, author_id, title, all_day, start_date, end_date, created_at, updated_at)"
                        + " VALUES (?, ?, '탈퇴 확인 일정', true, '2026-12-10', '2026-12-11', now(), now())",
                islandId,
                authorId);
    }

    private void insertChat(long islandId, long senderId) {
        jdbcTemplate.update(
                "INSERT INTO chat_messages (island_id, sender_id, content, sent_at) VALUES (?, ?, '안녕', now())",
                islandId,
                senderId);
    }

    private void insertOwnedItemAndLedger(long userId) {
        Long itemId = jdbcTemplate.queryForObject("SELECT min(id) FROM items", Long.class);
        jdbcTemplate.update(
                "INSERT INTO user_items (user_id, item_id, created_at, updated_at) VALUES (?, ?, now(), now())",
                userId,
                itemId);
        jdbcTemplate.update(
                "INSERT INTO currency_ledger (user_id, amount, reason, item_id, created_at, updated_at)"
                        + " VALUES (?, -50, 'PURCHASE', ?, now(), now())",
                userId,
                itemId);
    }

    private void insertPayment(long userId) {
        jdbcTemplate.update(
                "INSERT INTO payments (order_id, user_id, package_id, amount, currency_amount, status, created_at, updated_at)"
                        + " SELECT ?, ?, min(id), 1000, 100, 'FAILED', now(), now() FROM currency_packages",
                "withdraw-test-" + userId,
                userId);
    }

    private void insertDailyRecord(long userId) {
        jdbcTemplate.update(
                "INSERT INTO daily_records (user_id, record_date, mood, content, created_at, updated_at)"
                        + " VALUES (?, '2026-12-10', 'GOOD', '산책했다', now(), now())",
                userId);
    }

    private void insertGoogleAccount(long userId) {
        jdbcTemplate.update(
                "INSERT INTO social_accounts (user_id, provider, provider_user_id, created_at, updated_at)"
                        + " VALUES (?, 'GOOGLE', ?, now(), now())",
                userId,
                "google-sub-" + userId);
    }
}
