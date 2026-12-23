package com.haruisland.shop;

import com.haruisland.shop.service.OwnedItemService;
import com.haruisland.shop.service.ShopCatalogService;
import com.haruisland.shop.service.WalletService;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 다른 기능이 상점 기능을 쓸 때 부르는 유일한 입구.
 *
 * <p>지갑은 가입 이벤트({@code UserSignedUpEvent})를 받는 {@code WalletOnSignup}이 만든다. 가입 코드가 상점 기능을 직접 부르지 않는다.
 */
@Component
@RequiredArgsConstructor
public class ShopFacade {

    private final WalletService walletService;
    private final OwnedItemService ownedItemService;
    private final ShopCatalogService shopCatalogService;

    /**
     * 탈퇴하는 회원의 상점 데이터를 지운다: 보유 아이템(user_items)과 지갑. 재화 내역(currency_ledger)은 추가만 하는 기록이라 남긴다.
     *
     * <p><b>탈퇴 처리와 같은 트랜잭션 안에서 불러야 한다.</b> 회원을 탈퇴 상태로 바꾸는 {@code @Transactional} 서비스 메서드 안에서 부른다.
     * 트랜잭션 밖에서 부르면 {@code IllegalTransactionStateException}이 난다. 탈퇴가 롤백되면 삭제도 함께 취소된다.
     *
     * <p>지울 것이 없으면 아무것도 하지 않으므로 여러 번 불러도 된다. 남은 재화는 돌려주지 않는다.
     *
     * @param userId 탈퇴하는 회원의 id
     */
    public void deleteUserData(Long userId) {
        // 지갑을 먼저 잠가, 진행 중인 구매(지갑을 잠그고 아이템을 넣음)가 끝난 뒤에 지운다.
        walletService.lockWallet(userId);
        ownedItemService.deleteOwnedItems(userId);
        walletService.deleteWallet(userId);
    }

    /**
     * 그 회원의 재화 잔액. 지갑이 없으면(없는 회원, 탈퇴한 회원) 0이고, 예외를 던지지 않는다.
     *
     * <p>예: 회원 탈퇴 경고 화면이 "남은 재화 120개가 삭제됩니다"를 실제 값으로 보여 줄 때.
     */
    public long balanceOf(Long userId) {
        return walletService.balanceOf(userId);
    }

    /**
     * 그 회원이 섬에 적용할 수 있는 테마인지. 섬 테마 적용({@code PUT /api/islands/{islandId}/theme})에서 섬장이 가진 테마인지 확인할 때 쓴다.
     *
     * <ul>
     *   <li>{@code themeItemId}가 {@code null}(기본 테마)이면 누구나 쓸 수 있으므로 true.
     *   <li>그 회원이 산 섬 테마면 true. 판매를 끝낸 테마도 이미 샀으면 true다.
     *   <li>없는 아이템, 테마가 아닌 아이템(아바타·섬 꾸미기), 사지 않은 테마는 예외 없이 false. 부르는 쪽은 false면 {@code 404 NOT_FOUND}를 준다.
     * </ul>
     *
     * @param userId 테마를 적용하려는 회원(섬장)의 id
     * @param themeItemId 적용할 테마 아이템의 id. 기본 테마로 되돌릴 때는 {@code null}
     */
    public boolean ownsTheme(Long userId, Long themeItemId) {
        Objects.requireNonNull(userId, "userId");
        if (themeItemId == null) {
            return true;
        }
        return ownedItemService.ownsTheme(userId, themeItemId);
    }

    /**
     * 섬 테마 아이템의 이름. 3D 화면이 하늘·바다·조명 색 묶음을 고르는 이름(items.asset_key, 예: {@code sunset})이다. 섬 조회 응답, 섬 입장
     * 스냅샷, 테마가 바뀔 때 보내는 {@code THEME}에 넣는다 (specs/shop.md "아이템 구매"의 섬 테마 적용).
     *
     * <ul>
     *   <li>{@code themeItemId}가 {@code null}(기본 테마)이면 null.
     *   <li>판매를 끝낸 테마도 이름을 준다 (이미 적용한 섬이 있을 수 있음).
     *   <li>없는 아이템이나 테마가 아닌 아이템이면 예외 없이 null. 화면은 null을 기본 테마로 그린다.
     * </ul>
     *
     * @param themeItemId 섬에 적용한 테마 아이템의 id ({@code islands.theme_item_id})
     */
    public String themeName(Long themeItemId) {
        if (themeItemId == null) {
            return null;
        }
        return shopCatalogService.themeName(themeItemId);
    }

    /**
     * 그 회원이 그 캐릭터나 펫을 뽑아 가졌는지. 아바타를 바꿀 때({@code PUT /api/me/avatar}) 확인한다.
     *
     * <p>누구나 쓰는 기본 캐릭터는 아이템이 아니라서 false다. 부르는 쪽이 먼저 걸러야 한다. 없는 이름도 예외 없이 false다.
     *
     * @param modelName 3D 모델 이름 (예: {@code character-robot}, {@code animal-dog})
     */
    public boolean ownsAvatarItem(Long userId, String modelName) {
        return ownedItemService.ownsAvatarItem(userId, modelName);
    }
}
