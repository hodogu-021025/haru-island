package com.haruisland.shop;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.auth.domain.User;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.support.IntegrationTest;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 결제 목록 ({@code GET /api/admin/payments}). 결제는 SQL로 넣고 테스트마다 롤백한다. */
@IntegrationTest
@Transactional
class AdminPaymentApiTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("최근 것부터 주고, 상태를 고르지 않으면 READY는 뺀다. 결제 id·회원 이름·패키지 이름이 있고 결제 키는 없다")
    void list() throws Exception {
        long adminId = insertUser("ADMIN", "관리자");
        long userId = insertUser("USER", "구매자");
        long done = insertPayment(userId, "DONE");
        insertPayment(userId, "READY");
        long refunding = insertPayment(userId, "REFUNDING");

        list(adminId, "userId", String.valueOf(userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(refunding))
                .andExpect(jsonPath("$.items[0].status").value("REFUNDING"))
                .andExpect(jsonPath("$.items[1].id").value(done))
                .andExpect(jsonPath("$.items[1].userId").value(userId))
                .andExpect(jsonPath("$.items[1].nickname").value(startsWith("구매자")))
                .andExpect(jsonPath("$.items[1].packageName").value("조개 100개"))
                .andExpect(jsonPath("$.items[1].amount").value(1000))
                .andExpect(jsonPath("$.items[1].currencyAmount").value(100))
                .andExpect(jsonPath("$.items[1].orderId").exists())
                .andExpect(jsonPath("$.items[1].approvedAt").exists())
                .andExpect(jsonPath("$.items[1].paymentKey").doesNotExist());
    }

    @Test
    @DisplayName("상태로 거를 수 있다: REFUNDING만 모아 보기(\"환불 확인 필요\"), READY도 골라서 볼 수 있다")
    void filterByStatus() throws Exception {
        long adminId = insertUser("ADMIN", "관리자");
        long userId = insertUser("USER", "구매자");
        insertPayment(userId, "DONE");
        long ready = insertPayment(userId, "READY");
        long refunding = insertPayment(userId, "REFUNDING");
        long cancelRequired = insertPayment(userId, "CANCEL_REQUIRED");
        list(adminId, "status", "CANCEL_REQUIRED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(cancelRequired))
                .andExpect(jsonPath("$.items[0].status").value("CANCEL_REQUIRED"));
        long other = insertUser("USER", "다른회원");
        long otherRefunding = insertPayment(other, "REFUNDING");

        list(adminId, "status", "REFUNDING", "size", "2")
                .andExpect(jsonPath("$.items[0].id").value(otherRefunding))
                .andExpect(jsonPath("$.items[1].id").value(refunding))
                .andExpect(jsonPath("$.items[*].status").value(everyItem(is("REFUNDING"))));
        list(adminId, "userId", String.valueOf(userId), "status", "READY")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(ready));
    }

    @Test
    @DisplayName("before와 size로 쪽을 넘긴다")
    void paging() throws Exception {
        long adminId = insertUser("ADMIN", "관리자");
        long userId = insertUser("USER", "구매자");
        long first = insertPayment(userId, "DONE");
        long second = insertPayment(userId, "FAILED");
        long third = insertPayment(userId, "CANCELED");

        list(adminId, "userId", String.valueOf(userId), "size", "2")
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.items[0].id").value(third))
                .andExpect(jsonPath("$.items[1].id").value(second));
        list(adminId, "userId", String.valueOf(userId), "size", "2", "before", String.valueOf(second))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first));
    }

    @Test
    @DisplayName("탈퇴한 회원의 결제는 \"탈퇴한 사용자\"로 보인다")
    void withdrawnUser() throws Exception {
        long adminId = insertUser("ADMIN", "관리자");
        long withdrawn = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, withdrawn_at, created_at, updated_at)"
                        + " VALUES (NULL, 'USER', 'WITHDRAWN', now(), now(), now()) RETURNING id",
                Long.class);
        insertPayment(withdrawn, "DONE");

        list(adminId, "userId", String.valueOf(withdrawn))
                .andExpect(jsonPath("$.items[0].nickname").value(User.WITHDRAWN_DISPLAY_NAME));
    }

    @Test
    @DisplayName("없는 상태나 1~100 밖의 size는 400이고, 관리자가 아니면 403이다")
    void errors() throws Exception {
        long adminId = insertUser("ADMIN", "관리자");
        long userId = insertUser("USER", "구매자");

        list(adminId, "status", "PAID").andExpect(status().isBadRequest());
        list(adminId, "size", "0").andExpect(status().isBadRequest());
        list(adminId, "size", "101").andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/payments").with(loggedInAs(userId, Role.USER)))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- 도우미

    /** 이름과 값을 번갈아 받는 쿼리 파라미터로 목록을 부른다. */
    private ResultActions list(long adminId, String... params) throws Exception {
        var request = get("/api/admin/payments").with(loggedInAs(adminId, Role.ADMIN));
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request);
    }

    // @WithAuthUser는 회원 번호를 고정값으로만 받아서, 테스트에서 만든 회원으로 로그인할 때는 이것을 쓴다.
    private static RequestPostProcessor loggedInAs(long userId, Role role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, role), null, List.of(new SimpleGrantedAuthority(role.authority()))));
    }

    private long insertUser(String role, String nickname) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                nickname + SEQ.incrementAndGet(),
                role);
    }

    private long insertPayment(long userId, String status) {
        boolean approved = !status.equals("READY") && !status.equals("FAILED");
        int n = SEQ.incrementAndGet();
        return jdbcTemplate.queryForObject(
                "INSERT INTO payments (order_id, user_id, package_id, amount, currency_amount, status, payment_key,"
                        + " approved_at, created_at, updated_at)"
                        + " VALUES (?, ?, ?, 1000, 100, ?, ?, ?, now(), now()) RETURNING id",
                Long.class,
                "haru_adminlist_" + n + "_" + System.nanoTime(),
                userId,
                jdbcTemplate.queryForObject("SELECT id FROM currency_packages WHERE name = '조개 100개'", Long.class),
                status,
                approved ? "tgen_adminlist_" + n + "_" + System.nanoTime() : null,
                approved ? java.sql.Timestamp.from(java.time.Instant.now()) : null);
    }
}
