package com.haruisland.shop.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.shop.client.TossCancelResult;
import com.haruisland.shop.client.TossPaymentsClient;
import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.PaymentStatus;
import com.haruisland.shop.repository.PaymentRepository;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RefundServiceTest {

    @Test
    @DisplayName("다른 환불이 진행 중이어도 늦은 요청은 원래 시도의 멱등키를 쓴다")
    void lateRequestUsesItsOriginalAttemptEvenIfAnotherAttemptIsRefunding() {
        var repository = mock(PaymentRepository.class);
        var toss = mock(TossPaymentsClient.class);
        var recorder = mock(RefundRecorder.class);
        var payment = mock(Payment.class);
        var service = new RefundService(repository, toss, recorder);
        var rejection = new TossCancelResult.Rejected("REJECTED", "취소 거절");
        given(recorder.start(10L, 20L, "사유")).willReturn(new RefundRecorder.RefundAttempt(payment, 0));
        given(payment.getOrderId()).willReturn("order-20");
        given(payment.getPaymentKey()).willReturn("test-key");
        // 앞 시도를 되돌리고 새 시도를 시작해도 상태는 다시 REFUNDING으로 보인다.
        given(repository.findStatusById(20L)).willReturn(Optional.of(PaymentStatus.REFUNDING));
        given(toss.cancel("test-key", "refund_order-20_0", RefundService.CANCEL_REASON))
                .willReturn(rejection);
        given(toss.cancelStatus("test-key")).willReturn(rejection);

        assertThatThrownBy(() -> service.refund(10L, 20L, "사유"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo(CommonErrorCode.CONFLICT));
        verify(recorder).rollback(20L, 0);
    }
}
