package com.haruisland.world;

/**
 * 누군가 섬에서 퇴장이 확정됐다 (specs/world.md "입장·퇴장과 좌표 정리"). 다른 섬 사람들에게 {@code LEAVE}를 보내는 바로 그 때 한 번 발행한다.
 *
 * <ul>
 *   <li>서버가 연결을 끊음 (로그아웃, 정지, 강제 종료, 섬 빠짐, 탈퇴)
 *   <li>연결이 끊긴 뒤 5초 퇴장 대기가 끝남
 *   <li>다른 섬으로 옮겨 들어감 (앞 섬에서 퇴장)
 * </ul>
 *
 * <p>5초 안에 다시 붙으면 퇴장이 아니어서 발행하지 않는다. 예: 음성·화상 기능은 받아서 그 섬 LiveKit 방에서도 내보낸다 (specs/media.md).
 *
 * <p><b>접속자 목록의 잠금 안에서</b> 발행되므로, 받는 쪽은 오래 걸리는 일(네트워크 요청 등)을 그 자리에서 하지 말고 다른 스레드로 넘긴다. 잠금을
 * 오래 잡으면 모든 섬의 입장·이동이 멈춘다. DB 트랜잭션과는 상관없는 메모리 이벤트라 {@code @EventListener}로 받는다.
 *
 * @param userId 퇴장한 사람
 * @param islandId 퇴장한 섬
 */
public record IslandLeftEvent(Long userId, Long islandId) {}
