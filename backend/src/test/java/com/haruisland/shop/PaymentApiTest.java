package com.haruisland.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.shop.client.TossPaymentsClient;
import com.haruisland.shop.client.TossResult;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.dto.ConfirmPaymentRequest;
import com.haruisland.shop.service.ChargeRecorder;
import com.haruisland.shop.service.PaymentService;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 재화 충전 (토스 테스트 결제). 토스는 가짜로 바꿔서 승인·거절·결과 모름을 흉내 낸다. 처음 판매하는 패키지(조개 100개 = 1,000원)로 확인한다.
 *
 * <p>테스트마다 롤백한다. 지갑은 SQL로 넣는다 (PurchaseApiTest와 같은 이유: JPA로 만든 지갑이 남아 있으면 잠그며 다시 읽을 때 예전 값을 봄).
 */
@IntegrationTest
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class PaymentApiTest {

    private static final String NOT_APPLIED_LOG = "토스 승인을 반영하지 못함";

    private static final AtomicInteger NICKNAMES = new AtomicInteger();
    private static final Instant APPROVED_AT = Instant.parse("2026-12-04T08:00:00Z");
    private static final String PAYMENT_KEY = "tgen_test_payment_key";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PaymentService paymentService;

    @Autowired
    ChargeRecorder chargeRecorder;

    @Autowired
    PlatformTransactionManager transactionManager;

    // 테스트 전체가 한 트랜잭션이라, 바뀐 값을 SQL로 확인하기 전에 DB로 보낸다.
    @Autowired
    EntityManager entityManager;

    @MockitoBean
    TossPaymentsClient tossPaymentsClient;

    @Test
    @DisplayName("주문을 만들면 패키지의 금액·재화 수량으로 READY 주문이 생긴다")
    void createOrder() throws Exception {
        long userId = insertUserWithBalance(0);

        mockMvc.perform(post("/api/payments/orders")
                        .with(loggedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"packageId\":" + packageId() + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").value(org.hamcrest.Matchers.startsWith("haru_")))
                .andExpect(jsonPath("$.orderName").value("조개 100개"))
                .andExpect(jsonPath("$.amount").value(1000))
                .andExpect(jsonPath("$.currencyAmount").value(100));

        assertThat(jdbcTemplate.queryForMap(
                        "SELECT amount, currency_amount, status, payment_key FROM payments WHERE user_id = ?", userId))
                .containsEntry("amount", 1000L)
                .containsEntry("currency_amount", 100L)
                .containsEntry("status", "READY")
                .containsEntry("payment_key", null);
    }

    @Test
    @DisplayName("없거나 판매를 끝낸 패키지는 NOT_FOUND, 패키지를 빼면 INVALID_INPUT이다")
    void createOrderInvalid() throws Exception {
        long userId = insertUserWithBalance(0);

        mockMvc.perform(post("/api/payments/orders")
                        .with(loggedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"packageId\":" + Long.MAX_VALUE + "}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mockMvc.perform(post("/api/payments/orders")
                        .with(loggedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("토스가 승인하면 주문이 DONE이 되고, 재화가 들어오고, 충전 내역이 남는다")
    void confirm() throws Exception {
        long userId = insertUserWithBalance(20);
        String orderId = createOrder(userId);
        tossApproves(orderId, 1000);

        confirmRequest(userId, orderId, 1000)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId))
                .andExpect(jsonPath("$.currencyAmount").value(100))
                .andExpect(jsonPath("$.balance").value(120));

        verify(tossPaymentsClient).confirm(PAYMENT_KEY, orderId, 1000);
        assertThat(balanceOf(userId)).isEqualTo(120L);
        Map<String, Object> payment = paymentRow(orderId);
        assertThat(payment).containsEntry("status", "DONE").containsEntry("payment_key", PAYMENT_KEY);
        assertThat(payment.get("approved_at")).isNotNull();
        assertThat(jdbcTemplate.queryForMap(
                        "SELECT l.amount, l.reason FROM currency_ledger l JOIN payments p ON p.id = l.payment_id"
                                + " WHERE p.order_id = ?",
                        orderId))
                .containsEntry("amount", 100L)
                .containsEntry("reason", "CHARGE");

        mockMvc.perform(get("/api/me/wallet").with(loggedInAs(userId)))
                .andExpect(jsonPath("$.balance").value(120))
                .andExpect(jsonPath("$.recentEntries[0].reason").value("CHARGE"));
    }

    @Test
    @DisplayName("금액이 주문과 다르면 토스를 부르지 않고 PAYMENT_AMOUNT_MISMATCH다")
    void amountMismatch() throws Exception {
        long userId = insertUserWithBalance(0);
        String orderId = createOrder(userId);

        confirmRequest(userId, orderId, 10)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAYMENT_AMOUNT_MISMATCH"));

        verifyNoInteractions(tossPaymentsClient);
        assertThat(paymentRow(orderId)).containsEntry("status", "READY");
        assertThat(balanceOf(userId)).isZero();
    }

    @Test
    @DisplayName("남의 주문이나 없는 주문은 NOT_FOUND다")
    void othersOrder() throws Exception {
        long ownerId = insertUserWithBalance(0);
        long otherId = insertUserWithBalance(0);
        String orderId = createOrder(ownerId);

        confirmRequest(otherId, orderId, 1000).andExpect(status().isNotFound());
        confirmRequest(otherId, "haru_no_such_order", 1000).andExpect(status().isNotFound());

        verifyNoInteractions(tossPaymentsClient);
    }

    @Test
    @DisplayName("성공 화면을 새로고침해 다시 승인을 요청하면 PAYMENT_ALREADY_PROCESSED이고 재화는 한 번만 들어온다")
    void confirmTwice() throws Exception {
        long userId = insertUserWithBalance(0);
        String orderId = createOrder(userId);
        tossApproves(orderId, 1000);

        confirmRequest(userId, orderId, 1000).andExpect(status().isOk());
        startNextRequest();
        confirmRequest(userId, orderId, 1000)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_ALREADY_PROCESSED"));

        verify(tossPaymentsClient, times(1)).confirm(anyString(), anyString(), anyLong());
        assertThat(balanceOf(userId)).isEqualTo(100L);
        assertThat(chargeCount(userId)).isOne();
    }

    @Test
    @DisplayName("토스가 거절하면 PAYMENT_CONFIRM_FAILED와 토스 문구, 주문은 FAILED이고 재화는 들어오지 않는다")
    void tossRejects() throws Exception {
        long userId = insertUserWithBalance(0);
        String orderId = createOrder(userId);
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong()))
                .willReturn(new TossResult.Rejected("REJECT_CARD_COMPANY", "카드사에서 거절했습니다"));

        confirmRequest(userId, orderId, 1000)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_CONFIRM_FAILED"))
                .andExpect(jsonPath("$.message").value("카드사에서 거절했습니다"));

        assertThat(paymentRow(orderId)).containsEntry("status", "FAILED");
        assertThat(balanceOf(userId)).isZero();
        assertThat(chargeCount(userId)).isZero();
    }

    @Test
    @DisplayName("승인 결과를 모르면 토스 결제 조회로 확인하고, 승인돼 있으면 재화를 넣는다")
    void unknownThenLookupApproved() throws Exception {
        long userId = insertUserWithBalance(0);
        String orderId = createOrder(userId);
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong()))
                .willReturn(new TossResult.Unknown("ResourceAccessException"));
        given(tossPaymentsClient.lookup(PAYMENT_KEY, orderId))
                .willReturn(new TossResult.Approved(PAYMENT_KEY, orderId, 1000, APPROVED_AT));

        confirmRequest(userId, orderId, 1000)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(100));

        assertThat(paymentRow(orderId)).containsEntry("status", "DONE");
    }

    @Test
    @DisplayName("조회로도 결과를 모르면 PAYMENT_CONFIRM_FAILED이고 주문은 READY로 남아 다시 승인할 수 있다")
    void unknownTwice() throws Exception {
        long userId = insertUserWithBalance(0);
        String orderId = createOrder(userId);
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong()))
                .willReturn(new TossResult.Unknown("ResourceAccessException"));
        given(tossPaymentsClient.lookup(anyString(), anyString()))
                .willReturn(new TossResult.Unknown("ResourceAccessException"));

        confirmRequest(userId, orderId, 1000)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_CONFIRM_FAILED"));
        assertThat(paymentRow(orderId)).containsEntry("status", "READY");
        assertThat(balanceOf(userId)).isZero();

        // 다시 요청하면 이어서 처리된다.
        tossApproves(orderId, 1000);
        confirmRequest(userId, orderId, 1000).andExpect(status().isOk());
        assertThat(balanceOf(userId)).isEqualTo(100L);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("토스 승인 뒤 반영이 실패하면(지갑 없음 등) 다시 시도하라는 502이고 주문은 READY로 남는다. 다시 승인하면 이어서 재화가 들어온다")
    void approveFailsAfterToss(CapturedOutput output) throws Exception {
        // 반영 트랜잭션이 실제로 롤백되는지 봐야 하므로 테스트 트랜잭션으로 감싸지 않는다.
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        long userId = tx.execute(status -> insertUserWithBalance(0));
        try {
            String orderId = paymentService.createOrder(userId, packageId()).orderId();
            // 반영 중 업무 규칙이 아닌 예외가 나게 지갑을 없앤다 (DB 연결 끊김 같은 경우를 대신함).
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            tossApproves(orderId, 1000);

            confirmRequest(userId, orderId, 1000)
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("PAYMENT_CONFIRM_FAILED"))
                    .andExpect(jsonPath("$.message").value("결제 결과를 반영하지 못했습니다. 잠시 후 다시 시도해 주세요"));

            assertThat(output).contains("토스 승인 뒤 반영하지 못함").contains(orderId);
            assertThat(paymentRow(orderId)).containsEntry("status", "READY");
            assertThat(chargeCount(userId)).isZero();

            // 원인이 풀린 뒤 같은 값으로 다시 승인하면 (토스는 같은 승인 결과를 줌) 이어서 처리된다.
            jdbcTemplate.update(
                    "INSERT INTO wallets (user_id, balance, created_at, updated_at) VALUES (?, 0, now(), now())",
                    userId);
            confirmRequest(userId, orderId, 1000)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.balance").value(100));

            assertThat(paymentRow(orderId)).containsEntry("status", "DONE");
            assertThat(balanceOf(userId)).isEqualTo(100L);
            assertThat(chargeCount(userId)).isOne();
        } finally {
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM currency_ledger WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM payments WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("토스 승인 응답 전에 탈퇴하면 충전하지 않고 주문 번호와 수동 취소 필요를 남긴다")
    void withdrawalWhileConfirming(CapturedOutput output) throws Exception {
        var tx = new TransactionTemplate(transactionManager);
        long userId = tx.execute(status -> insertUserWithBalance(0));
        try {
            String orderId = paymentService.createOrder(userId, packageId()).orderId();
            given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong()))
                    .willAnswer(call -> {
                        tx.executeWithoutResult(status -> {
                            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
                            jdbcTemplate.update("""
                            UPDATE users SET status = 'WITHDRAWN', nickname = NULL, email = NULL,
                                password_hash = NULL, withdrawn_at = now() WHERE id = ?
                            """, userId);
                        });
                        return new TossResult.Approved(PAYMENT_KEY, orderId, 1000, APPROVED_AT);
                    });

            confirmRequest(userId, orderId, 1000)
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("PAYMENT_CONFIRM_FAILED"))
                    .andExpect(jsonPath("$.message").value("결제 승인 중 회원 탈퇴가 처리됐습니다. 결제 취소 확인이 필요합니다"));

            assertThat(paymentRow(orderId)).containsEntry("status", "CANCEL_REQUIRED");
            assertThat(chargeCount(userId)).isZero();
            assertThat(output).contains("탈퇴한 회원의 결제 승인, 토스 수동 취소 필요: orderId=" + orderId);
        } finally {
            jdbcTemplate.update("DELETE FROM currency_ledger WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM payments WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @DisplayName("토스가 승인한 결제가 이 주문과 다르면(다른 주문·금액) 재화를 넣지 않는다")
    void approvedForAnotherOrder() throws Exception {
        long userId = insertUserWithBalance(0);
        String orderId = createOrder(userId);
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong()))
                .willReturn(new TossResult.Approved(PAYMENT_KEY, "haru_other_order", 1000, APPROVED_AT));

        confirmRequest(userId, orderId, 1000)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_CONFIRM_FAILED"));

        assertThat(paymentRow(orderId)).containsEntry("status", "READY");
        assertThat(balanceOf(userId)).isZero();
    }

    @Test
    @DisplayName("내 결제 내역에는 내 승인·실패 주문만 최신순으로 나오고, 결제창만 연 주문은 빠진다")
    void listMine() throws Exception {
        long userId = insertUserWithBalance(0);
        long otherId = insertUserWithBalance(0);
        String doneOrderId = createOrder(userId);
        tossApproves(doneOrderId, 1000);
        confirmRequest(userId, doneOrderId, 1000).andExpect(status().isOk());
        createOrder(userId); // READY로 남는 주문
        String othersOrderId = createOrder(otherId);
        tossApproves(othersOrderId, 1000, "tgen_other_payment_key");
        confirmRequest(otherId, othersOrderId, 1000).andExpect(status().isOk());
        startNextRequest();

        mockMvc.perform(get("/api/payments/me").with(loggedInAs(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].orderId").value(doneOrderId))
                .andExpect(jsonPath("$.items[0].packageName").value("조개 100개"))
                .andExpect(jsonPath("$.items[0].amount").value(1000))
                .andExpect(jsonPath("$.items[0].currencyAmount").value(100))
                .andExpect(jsonPath("$.items[0].status").value("DONE"));
    }

    @Test
    @DisplayName("주문 만들기는 사용자별로 1분에 10번까지다 (넘으면 TOO_MANY_REQUESTS)")
    void createOrderRateLimited() throws Exception {
        long userId = insertUserWithBalance(0);
        for (int i = 0; i < 10; i++) {
            createOrder(userId);
        }

        mockMvc.perform(post("/api/payments/orders")
                        .with(loggedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"packageId\":" + packageId() + "}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM payments WHERE user_id = ?", Long.class, userId))
                .isEqualTo(10L);
    }

    @Test
    @DisplayName("실패로 적었던 주문이라도 토스가 승인했다고 확인해 주면 DONE으로 바꾸고 재화를 넣는다 (마지막 방어선)")
    void approveFailedOrder() throws Exception {
        long userId = insertUserWithBalance(0);
        String orderId = createOrder(userId);
        jdbcTemplate.update("UPDATE payments SET status = 'FAILED' WHERE order_id = ?", orderId);

        chargeRecorder.approve(paymentIdOf(orderId), PAYMENT_KEY, APPROVED_AT);

        assertThat(paymentRow(orderId)).containsEntry("status", "DONE");
        assertThat(balanceOf(userId)).isEqualTo(100L);
        assertThat(chargeCount(userId)).isOne();
    }

    @Test
    @DisplayName("환불 중·취소된 주문에는 승인을 반영하지 않는다")
    void doesNotApproveRefundingOrder(CapturedOutput output) throws Exception {
        long userId = insertUserWithBalance(0);
        String orderId = createOrder(userId);
        jdbcTemplate.update(
                "UPDATE payments SET status = 'CANCELED', payment_key = 'tgen_old_key', approved_at = now(),"
                        + " canceled_at = now() WHERE order_id = ?",
                orderId);

        assertThatThrownBy(() -> chargeRecorder.approve(paymentIdOf(orderId), PAYMENT_KEY, APPROVED_AT))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ShopErrorCode.PAYMENT_ALREADY_PROCESSED);
        assertThat(paymentRow(orderId)).containsEntry("status", "CANCELED");
        assertThat(balanceOf(userId)).isZero();
        assertThat(output).contains(NOT_APPLIED_LOG);
    }

    @Test
    @DisplayName("로그인하지 않으면 주문·승인·내역 모두 쓸 수 없다")
    void requiresLogin() throws Exception {
        mockMvc.perform(post("/api/payments/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"packageId\":1}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/payments/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentKey\":\"k\",\"orderId\":\"o\",\"amount\":1000}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/payments/me")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("DB가 주문 없는 충전 내역을 막는다")
    void chargeLedgerNeedsPayment() {
        long userId = insertUserWithBalance(0);

        assertThatThrownBy(() -> jdbcTemplate.update(
                        "INSERT INTO currency_ledger (user_id, amount, reason, created_at, updated_at)"
                                + " VALUES (?, 100, 'CHARGE', now(), now())",
                        userId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_currency_ledger_payment");
    }

    @Test
    @DisplayName("DB가 아이템 없는 구매 내역을 막는다")
    void purchaseLedgerNeedsItem() {
        long userId = insertUserWithBalance(0);

        assertThatThrownBy(() -> jdbcTemplate.update(
                        "INSERT INTO currency_ledger (user_id, amount, reason, created_at, updated_at)"
                                + " VALUES (?, -50, 'PURCHASE', now(), now())",
                        userId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_currency_ledger_purchase_item");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("두 탭에서 동시에 승인을 요청해도 하나만 재화를 넣고 나머지는 PAYMENT_ALREADY_PROCESSED다. 정상 경우라 ERROR 로그를 남기지 않는다")
    void concurrentConfirm(CapturedOutput output) throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        long userId = tx.execute(status -> insertUserWithBalance(0));
        String orderId = paymentService.createOrder(userId, packageId()).orderId();
        tossApproves(orderId, 1000);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                Callable<String> confirm = () -> {
                    ready.countDown();
                    start.await();
                    try {
                        paymentService.confirm(userId, new ConfirmPaymentRequest(PAYMENT_KEY, orderId, 1000L));
                        return "OK";
                    } catch (BusinessException e) {
                        return e.getErrorCode().code();
                    }
                };
                results.add(executor.submit(confirm));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get(10, TimeUnit.SECONDS));
            }

            assertThat(outcomes).containsExactlyInAnyOrder("OK", ShopErrorCode.PAYMENT_ALREADY_PROCESSED.code());
            assertThat(balanceOf(userId)).isEqualTo(100L);
            assertThat(chargeCount(userId)).isOne();
            assertThat(output).doesNotContain(NOT_APPLIED_LOG);
        } finally {
            executor.shutdownNow();
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM currency_ledger WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM payments WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("첫 승인이 토스에서 처리되는 동안 두 번째 요청이 와도, 주문은 실패가 되지 않고 첫 요청이 재화를 넣는다")
    void secondConfirmWhileFirstIsProcessing() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        long userId = tx.execute(status -> insertUserWithBalance(0));
        String orderId = paymentService.createOrder(userId, packageId()).orderId();
        CountDownLatch secondDone = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        // 첫 호출은 두 번째 요청이 끝날 때까지 토스가 처리 중인 것처럼 기다렸다가 승인한다.
        // 두 번째 호출은 토스가 409 IDEMPOTENT_REQUEST_PROCESSING을 준 것과 같다 (클라이언트가 Unknown으로 바꿈).
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong())).willAnswer(invocation -> {
            if (calls.incrementAndGet() == 1) {
                secondDone.await(10, TimeUnit.SECONDS);
                return new TossResult.Approved(PAYMENT_KEY, orderId, 1000, APPROVED_AT);
            }
            return new TossResult.Unknown("IDEMPOTENT_REQUEST_PROCESSING");
        });
        given(tossPaymentsClient.lookup(anyString(), anyString())).willReturn(new TossResult.Unknown("IN_PROGRESS"));
        ConfirmPaymentRequest request = new ConfirmPaymentRequest(PAYMENT_KEY, orderId, 1000L);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<String> first = executor.submit(() -> outcomeOf(() -> paymentService.confirm(userId, request)));
            while (calls.get() < 1) {
                Thread.onSpinWait();
            }
            String second = outcomeOf(() -> paymentService.confirm(userId, request));
            secondDone.countDown();

            assertThat(second).isEqualTo(ShopErrorCode.PAYMENT_CONFIRM_FAILED.code());
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo("OK");
            assertThat(paymentRow(orderId)).containsEntry("status", "DONE");
            assertThat(balanceOf(userId)).isEqualTo(100L);
        } finally {
            executor.shutdownNow();
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM currency_ledger WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM payments WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    // ---------------------------------------------------------------- 도우미

    private static String outcomeOf(Runnable confirm) {
        try {
            confirm.run();
            return "OK";
        } catch (BusinessException e) {
            return e.getErrorCode().code();
        }
    }

    private long paymentIdOf(String orderId) {
        return jdbcTemplate.queryForObject("SELECT id FROM payments WHERE order_id = ?", Long.class, orderId);
    }

    private String createOrder(long userId) throws Exception {
        String body = mockMvc.perform(post("/api/payments/orders")
                        .with(loggedInAs(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"packageId\":" + packageId() + "}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(body, "$.orderId");
    }

    private org.springframework.test.web.servlet.ResultActions confirmRequest(long userId, String orderId, long amount)
            throws Exception {
        return mockMvc.perform(post("/api/payments/confirm")
                .with(loggedInAs(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentKey\":\"" + PAYMENT_KEY + "\",\"orderId\":\"" + orderId + "\",\"amount\":" + amount
                        + "}"));
    }

    private void tossApproves(String orderId, long amount) {
        tossApproves(orderId, amount, PAYMENT_KEY);
    }

    // 결제 키는 결제마다 다르다 (payments.payment_key unique). 한 테스트에서 두 결제를 승인할 때는 다른 키를 준다.
    private void tossApproves(String orderId, long amount, String paymentKey) {
        given(tossPaymentsClient.confirm(anyString(), anyString(), anyLong()))
                .willReturn(new TossResult.Approved(paymentKey, orderId, amount, APPROVED_AT));
    }

    // @WithAuthUser는 회원 번호를 고정값으로만 받아서, 테스트에서 만든 회원으로 로그인할 때는 이것을 쓴다.
    private static RequestPostProcessor loggedInAs(long userId) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, Role.USER), null, List.of(new SimpleGrantedAuthority(Role.USER.authority()))));
    }

    private long packageId() {
        return jdbcTemplate.queryForObject("SELECT id FROM currency_packages WHERE name = '조개 100개'", Long.class);
    }

    private Map<String, Object> paymentRow(String orderId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForMap(
                "SELECT status, payment_key, approved_at FROM payments WHERE order_id = ?", orderId);
    }

    private long balanceOf(long userId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForObject("SELECT balance FROM wallets WHERE user_id = ?", Long.class, userId);
    }

    private long chargeCount(long userId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM currency_ledger WHERE user_id = ? AND reason = 'CHARGE'", Long.class, userId);
    }

    // 회원은 제약이 가장 적은 "구글로만 가입한 회원" 모양 (이메일·비밀번호 없음).
    private long insertUserWithBalance(long balance) {
        long userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, 'USER', 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "충전" + NICKNAMES.incrementAndGet());
        jdbcTemplate.update(
                "INSERT INTO wallets (user_id, balance, created_at, updated_at) VALUES (?, ?, now(), now())",
                userId,
                balance);
        return userId;
    }

    /**
     * 실제 요청은 각자 새 영속성 컨텍스트에서 주문을 읽는다. 테스트는 한 트랜잭션이라 앞 요청이 읽은 주문(READY)이 남아 있으므로, 다음 요청
     * 전에 비워서 실제처럼 DB의 최신 상태를 읽게 한다.
     */
    private void startNextRequest() {
        entityManager.flush();
        entityManager.clear();
    }

    private void flushIfInTransaction() {
        if (entityManager.isJoinedToTransaction()) {
            entityManager.flush();
        }
    }
}
