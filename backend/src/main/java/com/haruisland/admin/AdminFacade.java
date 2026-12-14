package com.haruisland.admin;

import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.admin.service.AdminActionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 다른 기능이 관리자 기능을 쓸 때 부르는 유일한 입구. */
@Component
@RequiredArgsConstructor
public class AdminFacade {

    private final AdminActionService actionService;

    /**
     * 관리자 조치를 이력에 남긴다 (specs/admin.md "조치 이력"). 신고 처리, 공지, 문의 답변, 환불, 재화 지급·회수, 메시지 가리기, 금칙어 변경에서
     * 부른다.
     *
     * <p><b>조치를 저장하는 트랜잭션 안에서</b> 부른다. 그래야 조치가 롤백될 때 기록도 함께 사라진다. 트랜잭션 밖에서 부르면
     * {@code IllegalTransactionStateException}이 난다 (부르는 쪽 서비스에 {@code @Transactional}을 빠뜨린 실수를 테스트에서 잡기 위해).
     *
     * @param adminId 조치한 관리자. {@code @AuthenticationPrincipal AuthUser}의 userId
     * @param targetId 대상 행의 id. 대상이 여럿이거나 없으면 null
     * @param reason 사유. 신고된 채팅 원문이나 개인 기록 내용은 넣지 않는다. 비었으면 null, 500글자가 넘으면 자른다
     * @return 남긴 조치의 id. 재화 지급·회수처럼 다른 기록에 조치를 이어 둘 때 쓴다 (필요 없으면 무시한다)
     */
    public Long recordAction(
            Long adminId, AdminActionType actionType, AdminTargetType targetType, Long targetId, String reason) {
        return actionService.record(adminId, actionType, targetType, targetId, reason);
    }
}
