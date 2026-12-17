package com.haruisland.chat.dto;

import com.haruisland.chat.domain.Warning;
import java.time.Instant;

/**
 * 내가 받은 경고 (specs/admin.md {@code GET /api/me/warnings}).
 *
 * <p>누가 신고했는지도, 어느 신고 때문인지도 담지 않는다. 알려 주면 신고한 사람을 찾아가 보복할 수 있기 때문이다. 사유는
 * 관리자가 쓴 것만 보여 준다.
 *
 * @param confirmedAt 확인한 시각. 아직 확인하지 않았으면 {@code null}이고, 화면은 이때 배너를 띄운다
 */
public record WarningResponse(Long id, String reason, Instant confirmedAt, Instant createdAt) {

    public static WarningResponse from(Warning warning) {
        return new WarningResponse(
                warning.getId(), warning.getReason(), warning.getConfirmedAt(), warning.getCreatedAt());
    }
}
