package com.haruisland.shop.service;

import com.haruisland.auth.domain.User;
import com.haruisland.shop.domain.CurrencyPackage;
import com.haruisland.shop.domain.Payment;
import com.haruisland.shop.domain.PaymentStatus;
import com.haruisland.shop.dto.AdminPaymentListResponse;
import com.haruisland.shop.dto.AdminPaymentResponse;
import com.haruisland.shop.repository.CurrencyPackageRepository;
import com.haruisland.shop.repository.PaymentRepository;
import com.haruisland.shop.repository.ShopUserRepository;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 결제 목록 (specs/shop.md "환불과 관리자 지급"). */
@Service
@RequiredArgsConstructor
public class AdminPaymentService {

    /** 상태를 고르지 않으면 결제창만 열고 끝낸 주문(READY)은 뺀다 (내 결제 내역과 같은 규칙). READY는 상태로 골라서 볼 수 있다. */
    private static final Set<PaymentStatus> DEFAULT_STATUSES = EnumSet.complementOf(EnumSet.of(PaymentStatus.READY));

    private final PaymentRepository paymentRepository;
    private final CurrencyPackageRepository currencyPackageRepository;
    private final ShopUserRepository shopUserRepository;

    /**
     * 결제를 최근 것부터 {@code size}개 준다. 다음 쪽은 받은 마지막 id를 {@code before}로 넘긴다.
     *
     * @param userId 이 회원의 결제만
     * @param status 이 상태만. {@code REFUNDING}이면 "환불 확인 필요"인 결제만 모아 본다
     */
    @Transactional(readOnly = true)
    public AdminPaymentListResponse list(Long userId, PaymentStatus status, Long before, int size) {
        Set<PaymentStatus> statuses = status == null ? DEFAULT_STATUSES : EnumSet.of(status);
        List<Payment> rows = paymentRepository.findBy(
                PaymentRepository.matching(userId, statuses, before),
                query -> query.sortBy(Sort.by(Sort.Direction.DESC, "id"))
                        .limit(size + 1)
                        .all());
        boolean hasMore = rows.size() > size;
        List<Payment> page = hasMore ? rows.subList(0, size) : rows;

        // toMap은 null 값을 받지 않아서 직접 담는다 (이름이 비어 있는 회원이 있어도 목록은 보여 준다).
        Map<Long, String> nicknames = new HashMap<>();
        for (User user : shopUserRepository.findAllByIdIn(
                page.stream().map(Payment::getUserId).collect(Collectors.toSet()))) {
            nicknames.put(user.getId(), user.displayName());
        }
        Map<Long, String> packageNames =
                currencyPackageRepository
                        .findAllById(page.stream().map(Payment::getPackageId).collect(Collectors.toSet()))
                        .stream()
                        .collect(Collectors.toMap(CurrencyPackage::getId, CurrencyPackage::getName));
        List<AdminPaymentResponse> items = page.stream()
                .map(payment -> AdminPaymentResponse.of(
                        payment, nicknames.get(payment.getUserId()), packageNames.get(payment.getPackageId())))
                .toList();
        return new AdminPaymentListResponse(items, hasMore);
    }
}
