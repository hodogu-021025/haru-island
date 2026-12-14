package com.haruisland.shop.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.Item;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.domain.UserItem;
import com.haruisland.shop.domain.Wallet;
import com.haruisland.shop.dto.PurchaseResponse;
import com.haruisland.shop.repository.CurrencyLedgerRepository;
import com.haruisland.shop.repository.ItemRepository;
import com.haruisland.shop.repository.UserItemRepository;
import com.haruisland.shop.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 재화로 아이템 사기 (specs/shop.md "아이템 구매"). 돈이 오가지 않으므로 토스를 부르지 않는다. */
@Service
@RequiredArgsConstructor
public class PurchaseService {

    private final ItemRepository itemRepository;
    private final WalletRepository walletRepository;
    private final UserItemRepository userItemRepository;
    private final CurrencyLedgerRepository currencyLedgerRepository;

    /**
     * 한 트랜잭션에서: 판매 중인지 확인 → 내 지갑 잠금 → 이미 가졌는지 → 잔액이 충분한지 → 잔액 차감, 내역(PURCHASE), 보유 추가.
     *
     * <p>가격은 서버의 items 값만 쓴다. 보유·잔액 확인을 지갑을 잠근 <b>뒤에</b> 해서, 두 탭에서 동시에 사도 하나씩 차례로 처리된다.
     */
    @Transactional
    public PurchaseResponse purchase(Long userId, Long itemId, Long expectedPrice) {
        Item item = itemRepository
                .findByIdAndOnSaleTrue(itemId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));

        // 가입 때 지갑이 함께 만들어지므로 없으면 데이터가 잘못된 것이다.
        Wallet wallet = walletRepository
                .findByUserIdForUpdate(userId)
                .orElseThrow(() -> new IllegalStateException("지갑이 없는 회원: " + userId));

        if (userItemRepository.existsByUserIdAndItemId(userId, item.getId())) {
            throw new BusinessException(ShopErrorCode.ITEM_ALREADY_OWNED);
        }
        if (expectedPrice != null && expectedPrice != item.getPrice()) {
            throw new BusinessException(CommonErrorCode.CONFLICT, "가격이 바뀌었어요. 새 가격을 확인해 주세요");
        }
        if (!wallet.canAfford(item.getPrice())) {
            throw new BusinessException(ShopErrorCode.INSUFFICIENT_BALANCE);
        }

        wallet.spend(item.getPrice());
        currencyLedgerRepository.save(CurrencyLedger.purchase(userId, item));
        userItemRepository.save(UserItem.of(userId, item.getId()));
        return new PurchaseResponse(item.getId(), wallet.getBalance());
    }
}
