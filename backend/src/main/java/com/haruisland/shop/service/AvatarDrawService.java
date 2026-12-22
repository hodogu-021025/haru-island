package com.haruisland.shop.service;

import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.shop.domain.CurrencyLedger;
import com.haruisland.shop.domain.DrawType;
import com.haruisland.shop.domain.Item;
import com.haruisland.shop.domain.ItemType;
import com.haruisland.shop.domain.ShopErrorCode;
import com.haruisland.shop.domain.UserItem;
import com.haruisland.shop.domain.Wallet;
import com.haruisland.shop.dto.DrawListResponse;
import com.haruisland.shop.dto.DrawListResponse.DrawItem;
import com.haruisland.shop.dto.DrawResponse;
import com.haruisland.shop.repository.CurrencyLedgerRepository;
import com.haruisland.shop.repository.ItemRepository;
import com.haruisland.shop.repository.UserItemRepository;
import com.haruisland.shop.repository.WalletRepository;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 캐릭터·펫 뽑기 (specs/shop.md "캐릭터·펫 뽑기"). */
@Service
@RequiredArgsConstructor
public class AvatarDrawService {

    /** 한 번 뽑는 값 (조개). 캐릭터와 펫이 같다. */
    public static final long PRICE = 30;

    private static final List<ItemType> DRAWABLE_TYPES =
            Arrays.stream(DrawType.values()).map(DrawType::getItemType).toList();

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ItemRepository itemRepository;
    private final WalletRepository walletRepository;
    private final UserItemRepository userItemRepository;
    private final CurrencyLedgerRepository currencyLedgerRepository;

    /** 뽑기에서 나오는 캐릭터·펫 전부와, 그중 그 회원이 가진 것 표시. */
    @Transactional(readOnly = true)
    public DrawListResponse list(Long userId) {
        Set<Long> ownedItemIds = userItemRepository.findItemIdsByUserId(userId);
        return new DrawListResponse(
                PRICE,
                itemRepository.findByTypeInOrderByIdAsc(DRAWABLE_TYPES).stream()
                        .map(item -> DrawItem.of(item, ownedItemIds.contains(item.getId())))
                        .toList());
    }

    /**
     * 아직 갖지 않은 것 가운데 하나를 같은 확률로 뽑는다. 한 트랜잭션에서: 내 지갑 잠금 → 남은 것이 있는지 → 가격·잔액 확인 → 뽑기 → 잔액 차감,
     * 내역(DRAW), 보유 추가.
     *
     * <p>남은 것과 잔액을 지갑을 잠근 <b>뒤에</b> 읽어서, 동시에 눌러도 하나씩 차례로 처리되고 같은 것이 두 번 나오지 않는다.
     */
    @Transactional
    public DrawResponse draw(Long userId, DrawType type, long expectedPrice) {
        // 가입 때 지갑이 함께 만들어지므로 없으면 데이터가 잘못된 것이다.
        Wallet wallet = walletRepository
                .findByUserIdForUpdate(userId)
                .orElseThrow(() -> new IllegalStateException("지갑이 없는 회원: " + userId));

        List<Item> remaining = itemRepository.findNotOwned(userId, type.getItemType());
        if (remaining.isEmpty()) {
            throw new BusinessException(ShopErrorCode.DRAW_COMPLETED);
        }
        if (expectedPrice != PRICE) {
            throw new BusinessException(CommonErrorCode.CONFLICT, "가격이 바뀌었어요. 새 가격을 확인해 주세요");
        }
        if (!wallet.canAfford(PRICE)) {
            throw new BusinessException(ShopErrorCode.INSUFFICIENT_BALANCE);
        }

        Item drawn = remaining.get(RANDOM.nextInt(remaining.size()));
        wallet.spend(PRICE);
        currencyLedgerRepository.save(CurrencyLedger.draw(userId, drawn, PRICE));
        userItemRepository.save(UserItem.of(userId, drawn.getId()));
        return DrawResponse.of(drawn, wallet.getBalance());
    }
}
