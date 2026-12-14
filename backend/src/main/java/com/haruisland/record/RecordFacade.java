package com.haruisland.record;

import com.haruisland.record.service.DailyRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 다른 기능이 하루 기록 기능을 쓸 때 부르는 유일한 입구. */
@Component
@RequiredArgsConstructor
public class RecordFacade {

    private final DailyRecordService dailyRecordService;

    /**
     * 탈퇴하는 회원의 하루 기록(daily_records)을 모두 지운다.
     *
     * <p><b>탈퇴 처리와 같은 트랜잭션 안에서 불러야 한다.</b> 회원을 탈퇴 상태로 바꾸는 {@code @Transactional} 서비스 메서드 안에서 부른다.
     * 트랜잭션 밖에서 부르면 {@code IllegalTransactionStateException}이 난다. 탈퇴가 롤백되면 삭제도 함께 취소된다.
     *
     * <p>지울 기록이 없으면 아무것도 하지 않으므로 여러 번 불러도 된다.
     *
     * @param userId 탈퇴하는 회원의 id
     */
    public void deleteUserData(Long userId) {
        dailyRecordService.deleteAllOf(userId);
    }
}
