package com.haruisland.shop.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.shop.client.TossCancelResult;
import com.haruisland.shop.client.TossPaymentsClient;
import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.PaymentStatus;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.dto.RefundResponse;
import com.haruisland.shop.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 관리자 환불 (specs/shop.md "환불과 관리자 지급"). 재화를 먼저 회수한 뒤 토스에 결제 취소를 요청한다.
 *
 * <ol>
 *   <li>{@link RefundRecorder#start}: 재화 회수, 주문 REFUNDING, 조치 이력 (이미 REFUNDING이면 건너뜀)
 *   <li>토스 결제 취소 (트랜잭션 밖). 거절이면 되돌리기 전에 결제를 조회해, 실제로는 취소돼 있지 않은지 확인한다
 *   <li>취소됨 → CANCELED. 취소되지 않음 → 재화를 되돌리고 DONE, {@code 502}. 결과를 모름 → REFUNDING으로 둠
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService {

    /**
     * 토스에 보내는 취소 사유. 관리자가 적은 사유는 조치 이력에만 남긴다: 다시 요청할 때 같은 멱등키에 다른 본문을 보내지 않게 고정 문구를 쓴다.
     */
    static final String CANCEL_REASON = "관리자 환불";

    /** 토스가 거절하면서 문구를 주지 않았을 때 쓰는 문구. 에러 코드의 기본 문구는 결제 승인용이라 환불에 맞지 않는다. */
    static final String CANCEL_FAILED_MESSAGE = "결제를 취소하지 못했습니다";

    private final PaymentRepository paymentRepository;
    private final TossPaymentsClient tossPaymentsClient;
    private final RefundRecorder refundRecorder;

    /**
     * 결제를 환불한다. 이 메서드에는 트랜잭션이 없다: 토스 응답을 기다리는 동안 DB 연결과 지갑 잠금을 붙잡지 않기 위해서다.
     *
     * @return 취소되면 상태 CANCELED, 토스 결과를 모르면 REFUNDING (같은 요청을 다시 보내면 이어서 처리)
     * @throws BusinessException 토스가 취소를 거절하면 재화를 되돌린 뒤 {@code 502 PAYMENT_CONFIRM_FAILED} (토스 문구, 없으면 "결제를
     *     취소하지 못했습니다"). 다른 요청이 먼저 처리했으면 {@code 409 CONFLICT}
     */
    public RefundResponse refund(Long adminId, Long paymentId, String reason) {
        refundRecorder.start(adminId, paymentId, reason);
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        // 이번 시도 번호(되돌린 횟수)는 상태보다 먼저 읽는다. 그사이 다른 요청이 거절을 되돌려 횟수가 늘었다면 아래 상태 확인이 DONE을 보고
        // 멈춰서, DONE으로 돌아간 결제에 새 키로 취소를 보내지 않는다.
        long attempt = refundRecorder.rollbackCount(payment);
        // 엔티티의 상태는 이 요청이 먼저 읽어 둔 값일 수 있어, 지금 상태는 DB에서 다시 읽는다.
        PaymentStatus status = paymentRepository.findStatusById(paymentId).orElseThrow();
        if (status == PaymentStatus.CANCELED) {
            // 다른 관리자의 요청이 그사이 취소를 마쳤다.
            return new RefundResponse(paymentId, status);
        }
        if (status != PaymentStatus.REFUNDING) {
            // 다른 관리자의 요청이 그사이 토스 거절로 되돌렸다.
            throw new BusinessException(CommonErrorCode.CONFLICT, "다른 요청이 먼저 처리했습니다. 결제 상태를 새로고침해 주세요");
        }

        TossCancelResult result =
                tossPaymentsClient.cancel(payment.getPaymentKey(), idempotencyKey(payment, attempt), CANCEL_REASON);
        if (result instanceof TossCancelResult.Rejected) {
            // 결과를 몰랐던 앞 요청이 실제로는 취소됐는데 이번 요청이 다른 이유로 거절될 수 있다.
            // 그때 재화를 되돌리면 돈과 재화를 모두 돌려주게 되므로, 아직 DONE인 것을 확인한 뒤에만 되돌린다.
            TossCancelResult checked = tossPaymentsClient.cancelStatus(payment.getPaymentKey());
            if (!(checked instanceof TossCancelResult.Rejected)) {
                result = checked;
            }
        }
        return switch (result) {
            case TossCancelResult.Canceled canceled -> {
                refundRecorder.complete(paymentId);
                yield new RefundResponse(paymentId, PaymentStatus.CANCELED);
            }
            case TossCancelResult.Rejected rejected -> {
                if (!refundRecorder.rollback(paymentId, attempt)) {
                    // 같은 시도의 다른 요청이 먼저 되돌렸거나, 되돌린 뒤 새로 시작한 환불이 진행 중이다.
                    throw new BusinessException(CommonErrorCode.CONFLICT, "다른 요청이 먼저 처리했습니다. 결제 상태를 새로고침해 주세요");
                }
                String message =
                        rejected.message() == null || rejected.message().isBlank()
                                ? CANCEL_FAILED_MESSAGE
                                : rejected.message();
                throw new BusinessException(ShopErrorCode.PAYMENT_CONFIRM_FAILED, message);
            }
            case TossCancelResult.Unknown unknown -> {
                // 재화는 이미 회수했고 토스 취소는 끝나지 않았다. 사람이 확인해 다시 눌러야 하므로 ERROR로 남긴다 (CONVENTIONS 로그 레벨).
                log.error("토스 결제 취소 결과를 모름, REFUNDING으로 둠: paymentId={}, reason={}", paymentId, unknown.reason());
                yield new RefundResponse(paymentId, PaymentStatus.REFUNDING);
            }
        };
    }

    /**
     * 환불 시도마다 고정된 멱등키 {@code refund_{orderId}_{되돌린 횟수}}.
     *
     * <ul>
     *   <li>결과를 몰라(REFUNDING) 다시 요청하면 횟수가 그대로라 같은 키: 토스가 같은 취소로 본다
     *   <li>토스가 거절해 되돌린 뒤 다시 환불하면 횟수가 늘어 새 키: 토스가 실패 응답을 같은 키에 저장해 두더라도 같은 거절만 돌려받지 않는다.
     *       되돌리기 전에 결제 조회로 아직 취소되지 않은 것을 확인하므로 새 키로 보내도 두 번 취소되지 않는다
     * </ul>
     */
    static String idempotencyKey(Payment payment, long attempt) {
        return "refund_" + payment.getOrderId() + "_" + attempt;
    }
}
