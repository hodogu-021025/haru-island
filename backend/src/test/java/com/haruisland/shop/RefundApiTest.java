package com.haruisland.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.security.AuthUser;
import com.haruisland.common.security.Role;
import com.haruisland.shop.client.TossCancelResult;
import com.haruisland.shop.client.TossPaymentsClient;
import com.haruisland.shop.service.RefundRecorder;
import com.haruisland.shop.service.RefundService;
import com.haruisland.support.IntegrationTest;
import jakarta.persistence.EntityManager;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 관리자 환불 ({@code POST /api/admin/payments/{id}/refund}). 토스는 가짜로 바꿔서 취소·거절·결과 모름을 흉내 낸다.
 *
 * <p>승인된 충전(1,000원, 조개 100개)은 SQL로 넣는다. 테스트마다 롤백한다.
 */
@IntegrationTest
@Transactional
class RefundApiTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    RefundService refundService;

    @Autowired
    RefundRecorder refundRecorder;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    EntityManager entityManager;

    @MockitoBean
    TossPaymentsClient tossPaymentsClient;

    @Test
    @DisplayName("토스가 취소하면 재화를 회수하고(REFUND 내역) 주문은 CANCELED, 조치 이력에 사유가 남는다")
    void refund() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(120);
        Paid paid = insertDonePayment(userId);
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Canceled());

        refund(adminId, paid.id(), "  중복 결제라고 문의함  ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentId").value(paid.id()))
                .andExpect(jsonPath("$.status").value("CANCELED"));

        // 토스에는 고정 사유와 멱등키(주문 번호 + 되돌린 횟수 0)를 보낸다.
        verify(tossPaymentsClient).cancel(paid.paymentKey(), "refund_" + paid.orderId() + "_0", "관리자 환불");
        verify(tossPaymentsClient, never()).cancelStatus(anyString());
        assertThat(balanceOf(userId)).isEqualTo(20L);
        Map<String, Object> payment = paymentRow(paid.id());
        assertThat(payment).containsEntry("status", "CANCELED");
        assertThat(payment.get("canceled_at")).isNotNull();
        assertThat(ledgerOf(paid.id())).containsExactly("REFUND:-100");
        assertThat(actionsOf(paid.id())).containsExactly("REFUND:" + adminId + ":중복 결제라고 문의함");
    }

    @Test
    @DisplayName("토스가 거절하고 결제가 아직 DONE이면, 재화를 되돌리고(REFUND_ROLLBACK) 주문은 DONE, 토스 문구로 502다")
    void tossRejects() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(120);
        Paid paid = insertDonePayment(userId);
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Rejected("NOT_CANCELABLE_PAYMENT", "취소할 수 없는 결제입니다"));
        given(tossPaymentsClient.cancelStatus(paid.paymentKey()))
                .willReturn(new TossCancelResult.Rejected("DONE", "결제가 취소되지 않았습니다"));

        refund(adminId, paid.id(), "사유")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_CONFIRM_FAILED"))
                .andExpect(jsonPath("$.message").value("취소할 수 없는 결제입니다"));

        assertThat(balanceOf(userId)).isEqualTo(120L);
        assertThat(paymentRow(paid.id())).containsEntry("status", "DONE").containsEntry("canceled_at", null);
        assertThat(ledgerOf(paid.id())).containsExactly("REFUND:-100", "REFUND_ROLLBACK:100");
        // 환불을 시도한 기록은 남는다 (결과는 주문 상태와 재화 내역으로 안다).
        assertThat(actionsOf(paid.id())).hasSize(1);

        // 되돌린 뒤에는 다시 환불할 수 있고, 되돌린 횟수가 늘어 새 멱등키로 보낸다
        // (토스가 같은 키에 거절 응답을 저장해 두더라도 같은 거절만 돌려받지 않게).
        startNextRequest();
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Canceled());
        refund(adminId, paid.id(), "다시").andExpect(jsonPath("$.status").value("CANCELED"));
        verify(tossPaymentsClient).cancel(paid.paymentKey(), "refund_" + paid.orderId() + "_0", "관리자 환불");
        verify(tossPaymentsClient).cancel(paid.paymentKey(), "refund_" + paid.orderId() + "_1", "관리자 환불");
        assertThat(balanceOf(userId)).isEqualTo(20L);
    }

    @Test
    @DisplayName("앞 시도의 늦은 거절은 되돌린 뒤 새로 시작한 환불을 되돌리지 않는다 (같은 시도 번호일 때만 되돌림)")
    void staleAttemptDoesNotRollBackNewAttempt() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(100);
        Paid paid = insertDonePayment(userId);
        // 첫 시도(0번)는 토스가 거절해 되돌림 → 되돌린 횟수 1
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Rejected("NOT_CANCELABLE_PAYMENT", "취소할 수 없는 결제입니다"));
        given(tossPaymentsClient.cancelStatus(paid.paymentKey()))
                .willReturn(new TossCancelResult.Rejected("DONE", "결제가 취소되지 않았습니다"));
        refund(adminId, paid.id(), "사유").andExpect(status().isBadGateway());
        // 다음 시도(1번)는 결과를 몰라 REFUNDING
        startNextRequest();
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Unknown("timeout"));
        refund(adminId, paid.id(), "다시").andExpect(jsonPath("$.status").value("REFUNDING"));
        startNextRequest();

        // 0번 시도의 거절이 늦게 도착한 것처럼 되돌리려 해도 건드리지 않는다.
        assertThat(refundRecorder.rollback(paid.id(), 0)).isFalse();
        assertThat(paymentRow(paid.id())).containsEntry("status", "REFUNDING");
        assertThat(balanceOf(userId)).isZero();

        // 1번 시도 자신의 거절이면 되돌린다.
        startNextRequest();
        assertThat(refundRecorder.rollback(paid.id(), 1)).isTrue();
        assertThat(paymentRow(paid.id())).containsEntry("status", "DONE");
        assertThat(balanceOf(userId)).isEqualTo(100L);
        assertThat(ledgerOf(paid.id()))
                .containsExactly("REFUND:-100", "REFUND_ROLLBACK:100", "REFUND:-100", "REFUND_ROLLBACK:100");
    }

    @Test
    @DisplayName("토스 취소가 됐는데 그사이 다른 요청이 주문을 DONE으로 되돌렸으면, 마무리가 CANCELED로 바꾸고 되돌린 재화를 다시 회수한다")
    void completeAfterRollbackReconciles() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(100);
        Paid paid = insertDonePayment(userId);
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Rejected("NOT_CANCELABLE_PAYMENT", "취소할 수 없는 결제입니다"));
        given(tossPaymentsClient.cancelStatus(paid.paymentKey()))
                .willReturn(new TossCancelResult.Rejected("DONE", "결제가 취소되지 않았습니다"));
        refund(adminId, paid.id(), "사유").andExpect(status().isBadGateway());
        startNextRequest();
        assertThat(paymentRow(paid.id())).containsEntry("status", "DONE");

        // 되돌린 뒤 다른 시도의 토스 취소가 성공해 마무리가 불린 경우
        refundRecorder.complete(paid.id());
        startNextRequest();

        assertThat(paymentRow(paid.id())).containsEntry("status", "CANCELED");
        assertThat(paymentRow(paid.id()).get("canceled_at")).isNotNull();
        assertThat(balanceOf(userId)).isZero();
        assertThat(ledgerOf(paid.id())).containsExactly("REFUND:-100", "REFUND_ROLLBACK:100", "REFUND:-100");

        // 다시 불러도 그대로다
        refundRecorder.complete(paid.id());
        startNextRequest();
        assertThat(balanceOf(userId)).isZero();
        assertThat(ledgerOf(paid.id())).hasSize(3);
    }

    @Test
    @DisplayName("마무리가 DONE을 바로잡을 때 되돌린 재화를 이미 써 버렸으면 CANCELED로만 바꾸고 잔액은 건드리지 않는다 (로그로 관리자 확인)")
    void completeAfterRollbackWithoutBalance() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(100);
        Paid paid = insertDonePayment(userId);
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Rejected("NOT_CANCELABLE_PAYMENT", "취소할 수 없는 결제입니다"));
        given(tossPaymentsClient.cancelStatus(paid.paymentKey()))
                .willReturn(new TossCancelResult.Rejected("DONE", "결제가 취소되지 않았습니다"));
        refund(adminId, paid.id(), "사유").andExpect(status().isBadGateway());
        startNextRequest();
        jdbcTemplate.update("UPDATE wallets SET balance = 30 WHERE user_id = ?", userId);

        refundRecorder.complete(paid.id());
        startNextRequest();

        assertThat(paymentRow(paid.id())).containsEntry("status", "CANCELED");
        assertThat(balanceOf(userId)).isEqualTo(30L);
        assertThat(ledgerOf(paid.id())).containsExactly("REFUND:-100", "REFUND_ROLLBACK:100");
    }

    @Test
    @DisplayName("토스가 문구 없이 거절하면 환불에 맞는 기본 문구로 502다")
    void tossRejectsWithoutMessage() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(100);
        Paid paid = insertDonePayment(userId);
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Rejected("UNKNOWN", " "));
        given(tossPaymentsClient.cancelStatus(paid.paymentKey()))
                .willReturn(new TossCancelResult.Rejected("DONE", "결제가 취소되지 않았습니다"));

        refund(adminId, paid.id(), "사유")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_CONFIRM_FAILED"))
                .andExpect(jsonPath("$.message").value("결제를 취소하지 못했습니다"));
        assertThat(balanceOf(userId)).isEqualTo(100L);
    }

    @Test
    @DisplayName("거절됐어도 조회해 보니 이미 취소돼 있으면(결과를 몰랐던 앞 요청이 취소됨) 재화를 되돌리지 않고 CANCELED로 끝낸다")
    void rejectedButAlreadyCanceled() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(100);
        Paid paid = insertDonePayment(userId);
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Rejected("NOT_CANCELABLE_PAYMENT", "취소할 수 없는 결제입니다"));
        given(tossPaymentsClient.cancelStatus(paid.paymentKey())).willReturn(new TossCancelResult.Canceled());

        refund(adminId, paid.id(), "사유")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"));

        assertThat(balanceOf(userId)).isZero();
        assertThat(paymentRow(paid.id())).containsEntry("status", "CANCELED");
        assertThat(ledgerOf(paid.id())).containsExactly("REFUND:-100");
    }

    @Test
    @DisplayName("거절 뒤 조회도 결과를 모르면 되돌리지 않고 REFUNDING으로 둔다")
    void rejectedThenLookupUnknown() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(100);
        Paid paid = insertDonePayment(userId);
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Rejected("NOT_CANCELABLE_PAYMENT", "취소할 수 없는 결제입니다"));
        given(tossPaymentsClient.cancelStatus(paid.paymentKey())).willReturn(new TossCancelResult.Unknown("timeout"));

        refund(adminId, paid.id(), "사유")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDING"));

        assertThat(balanceOf(userId)).isZero();
        assertThat(paymentRow(paid.id())).containsEntry("status", "REFUNDING");
        assertThat(ledgerOf(paid.id())).containsExactly("REFUND:-100");
    }

    @Test
    @DisplayName("토스 결과를 모르면 REFUNDING으로 두고, 다시 누르면 재화를 또 회수하지 않고 같은 멱등키로 취소를 이어서 한다")
    void unknownThenRetry() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(150);
        Paid paid = insertDonePayment(userId);
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Unknown("SocketTimeoutException"));

        refund(adminId, paid.id(), "사유")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDING"));
        assertThat(balanceOf(userId)).isEqualTo(50L);
        assertThat(paymentRow(paid.id())).containsEntry("status", "REFUNDING");

        startNextRequest();
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Canceled());
        refund(adminId, paid.id(), "확인")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"));

        verify(tossPaymentsClient, times(2)).cancel(paid.paymentKey(), "refund_" + paid.orderId() + "_0", "관리자 환불");
        assertThat(balanceOf(userId)).isEqualTo(50L);
        assertThat(paymentRow(paid.id())).containsEntry("status", "CANCELED");
        assertThat(ledgerOf(paid.id())).containsExactly("REFUND:-100");
        assertThat(actionsOf(paid.id())).containsExactly("REFUND:" + adminId + ":사유");
    }

    @Test
    @DisplayName("환불 중에 회원이 탈퇴한 뒤 토스가 거절하면, 재화는 돌려주지 않고 주문만 DONE으로 돌린다")
    void rollbackAfterWithdrawal() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(100);
        Paid paid = insertDonePayment(userId);
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Unknown("timeout"));
        refund(adminId, paid.id(), "사유").andExpect(jsonPath("$.status").value("REFUNDING"));

        startNextRequest();
        jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Rejected("NOT_CANCELABLE_PAYMENT", "취소할 수 없는 결제입니다"));
        given(tossPaymentsClient.cancelStatus(paid.paymentKey()))
                .willReturn(new TossCancelResult.Rejected("DONE", "결제가 취소되지 않았습니다"));
        refund(adminId, paid.id(), "사유").andExpect(status().isBadGateway());

        assertThat(paymentRow(paid.id())).containsEntry("status", "DONE");
        assertThat(ledgerOf(paid.id())).containsExactly("REFUND:-100");
    }

    @Test
    @DisplayName("충전한 재화를 써서 잔액이 모자라거나, 승인 전·이미 환불한 결제, 탈퇴한 회원이면 409이고 토스를 부르지 않는다")
    void notAllowed() throws Exception {
        long adminId = insertUser("ADMIN");

        long spentUser = insertUserWithBalance(99);
        Paid spent = insertDonePayment(spentUser);
        refund(adminId, spent.id(), "사유")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("충전한 재화를 이미 써서 환불할 수 없습니다"));
        assertThat(balanceOf(spentUser)).isEqualTo(99L);
        assertThat(paymentRow(spent.id())).containsEntry("status", "DONE");
        assertThat(ledgerOf(spent.id())).isEmpty();
        assertThat(actionsOf(spent.id())).isEmpty();

        long readyUser = insertUserWithBalance(500);
        long ready = insertPayment(readyUser, "READY");
        refund(adminId, ready, "사유")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("승인되지 않은 결제는 환불할 수 없습니다"));
        // 토스에서는 승인됐을 수 있는 결제라 "승인되지 않은 결제"라고 답하지 않는다.
        long cancelRequired = insertPayment(readyUser, "CANCEL_REQUIRED");
        refund(adminId, cancelRequired, "사유")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("재화를 지급하지 않은 결제입니다. 토스 상점관리자에서 주문 번호로 직접 취소해 주세요"));
        long failed = insertPayment(readyUser, "FAILED");
        refund(adminId, failed, "사유").andExpect(status().isConflict());
        long canceled = insertPayment(readyUser, "CANCELED");
        refund(adminId, canceled, "사유")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("이미 환불한 결제입니다"));

        long withdrawnUser = insertUserWithBalance(500);
        Paid withdrawn = insertDonePayment(withdrawnUser);
        jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", withdrawnUser);
        refund(adminId, withdrawn.id(), "사유")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("탈퇴한 회원의 결제는 환불할 수 없습니다"));

        refund(adminId, missingPaymentId(), "사유")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        verifyNoInteractions(tossPaymentsClient);
    }

    @Test
    @DisplayName("사유가 없거나 200자를 넘으면 400이고, 관리자가 아니면 403이다")
    void validationAndAuth() throws Exception {
        long adminId = insertUser("ADMIN");
        long userId = insertUserWithBalance(100);
        Paid paid = insertDonePayment(userId);

        refund(adminId, paid.id(), "   ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        refund(adminId, paid.id(), "가".repeat(201)).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/admin/payments/{id}/refund", paid.id())
                        .with(loggedInAs(userId, Role.USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"사유\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(tossPaymentsClient);
        assertThat(balanceOf(userId)).isEqualTo(100L);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("두 관리자가 동시에 환불해도 재화는 한 번만 회수하고, 조치 이력도 하나다")
    void concurrentRefund() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        long adminId = tx.execute(status -> insertUser("ADMIN"));
        long userId = tx.execute(status -> insertUserWithBalance(300));
        Paid paid = tx.execute(status -> insertDonePayment(userId));
        given(tossPaymentsClient.cancel(anyString(), anyString(), anyString()))
                .willReturn(new TossCancelResult.Canceled());
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                Callable<String> refund = () -> {
                    ready.countDown();
                    start.await();
                    try {
                        return refundService
                                .refund(adminId, paid.id(), "사유")
                                .status()
                                .name();
                    } catch (BusinessException e) {
                        return e.getErrorCode().code();
                    }
                };
                results.add(executor.submit(refund));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get(10, TimeUnit.SECONDS));
            }

            assertThat(outcomes).containsOnly("CANCELED");
            assertThat(balanceOf(userId)).isEqualTo(200L);
            assertThat(ledgerOf(paid.id())).containsExactly("REFUND:-100");
            assertThat(actionsOf(paid.id())).hasSize(1);
            assertThat(paymentRow(paid.id())).containsEntry("status", "CANCELED");
        } finally {
            executor.shutdownNow();
            // 이 테스트는 실제로 커밋하므로 직접 지운다.
            jdbcTemplate.update("DELETE FROM admin_actions WHERE admin_id = ?", adminId);
            jdbcTemplate.update("DELETE FROM currency_ledger WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM payments WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM wallets WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?)", userId, adminId);
        }
    }

    // ---------------------------------------------------------------- 도우미

    private record Paid(long id, String orderId, String paymentKey) {}

    private ResultActions refund(long adminId, long paymentId, String reason) throws Exception {
        return mockMvc.perform(post("/api/admin/payments/{id}/refund", paymentId)
                .with(loggedInAs(adminId, Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"" + reason + "\"}"));
    }

    // @WithAuthUser는 회원 번호를 고정값으로만 받아서, 테스트에서 만든 회원으로 로그인할 때는 이것을 쓴다.
    private static RequestPostProcessor loggedInAs(long userId, Role role) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId, role), null, List.of(new SimpleGrantedAuthority(role.authority()))));
    }

    private Paid insertDonePayment(long userId) {
        int n = SEQ.incrementAndGet();
        String orderId = "haru_refund_" + n + "_" + System.nanoTime();
        String paymentKey = "tgen_refund_" + n + "_" + System.nanoTime();
        long id = jdbcTemplate.queryForObject(
                "INSERT INTO payments (order_id, user_id, package_id, amount, currency_amount, status, payment_key,"
                        + " approved_at, created_at, updated_at)"
                        + " VALUES (?, ?, ?, 1000, 100, 'DONE', ?, now(), now(), now()) RETURNING id",
                Long.class,
                orderId,
                userId,
                packageId(),
                paymentKey);
        return new Paid(id, orderId, paymentKey);
    }

    private long insertPayment(long userId, String status) {
        boolean approved = !status.equals("READY") && !status.equals("FAILED");
        int n = SEQ.incrementAndGet();
        return jdbcTemplate.queryForObject(
                "INSERT INTO payments (order_id, user_id, package_id, amount, currency_amount, status, payment_key,"
                        + " approved_at, created_at, updated_at)"
                        + " VALUES (?, ?, ?, 1000, 100, ?, ?, ?, now(), now()) RETURNING id",
                Long.class,
                "haru_refund_" + n + "_" + System.nanoTime(),
                userId,
                packageId(),
                status,
                approved ? "tgen_refund_" + n + "_" + System.nanoTime() : null,
                approved ? java.sql.Timestamp.from(java.time.Instant.now()) : null);
    }

    private long missingPaymentId() {
        return jdbcTemplate.queryForObject("SELECT COALESCE(MAX(id), 0) + 1000 FROM payments", Long.class);
    }

    private long packageId() {
        return jdbcTemplate.queryForObject("SELECT id FROM currency_packages WHERE name = '조개 100개'", Long.class);
    }

    // 회원은 제약이 가장 적은 "구글로만 가입한 회원" 모양 (이메일·비밀번호 없음).
    private long insertUser(String role) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (nickname, role, status, created_at, updated_at)"
                        + " VALUES (?, ?, 'ACTIVE', now(), now()) RETURNING id",
                Long.class,
                "환불" + SEQ.incrementAndGet(),
                role);
    }

    private long insertUserWithBalance(long balance) {
        long userId = insertUser("USER");
        jdbcTemplate.update(
                "INSERT INTO wallets (user_id, balance, created_at, updated_at) VALUES (?, ?, now(), now())",
                userId,
                balance);
        return userId;
    }

    private long balanceOf(long userId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForObject("SELECT balance FROM wallets WHERE user_id = ?", Long.class, userId);
    }

    private Map<String, Object> paymentRow(long paymentId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForMap("SELECT status, canceled_at FROM payments WHERE id = ?", paymentId);
    }

    private List<String> ledgerOf(long paymentId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForList(
                "SELECT reason || ':' || amount FROM currency_ledger WHERE payment_id = ? ORDER BY id",
                String.class,
                paymentId);
    }

    private List<String> actionsOf(long paymentId) {
        flushIfInTransaction();
        return jdbcTemplate.queryForList(
                "SELECT action_type || ':' || admin_id || ':' || reason FROM admin_actions"
                        + " WHERE target_type = 'PAYMENT' AND target_id = ? ORDER BY id",
                String.class,
                paymentId);
    }

    /**
     * 실제 요청은 각자 새 영속성 컨텍스트에서 주문을 읽는다. 테스트는 한 트랜잭션이라 앞 요청이 읽은 주문(DONE)이 남아 있으므로, 다음 요청 전에
     * 비워서 실제처럼 DB의 최신 상태를 읽게 한다.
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
