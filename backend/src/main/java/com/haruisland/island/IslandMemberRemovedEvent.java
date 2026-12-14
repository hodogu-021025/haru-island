package com.haruisland.island;

/**
 * 누군가 섬에서 빠졌다 (나가기·내보내기·탈퇴). 소속 변경과 같은 트랜잭션에서 발행한다.
 *
 * <p>받는 쪽은 {@code @TransactionalEventListener(phase = AFTER_COMMIT)}로 받는다 (CONVENTIONS.md "커밋 뒤에 실행할 일"). 예:
 * 실시간 기능은 그 사람이 이 섬에 들어가 있으면 WebSocket을 close 4006 {@code ISLAND_ACCESS_REVOKED}로 닫고, 다른 섬에 있으면 알림만
 * 보낸다 (specs/island.md "나가기 · 내보내기").
 *
 * @param islandId 빠진 섬
 * @param userId 빠진 사람
 * @param reason 스스로 나갔는지(탈퇴 포함), 섬장이 내보냈는지, 섬장이 탈퇴해 섬이 지워졌는지
 */
public record IslandMemberRemovedEvent(Long islandId, Long userId, Reason reason) {

    public enum Reason {
        /** 섬원이 스스로 나감 */
        LEFT,
        /** 섬장이 내보냄 */
        KICKED,
        /** 섬장이 탈퇴해 섬이 지워짐 */
        ISLAND_DELETED
    }
}
