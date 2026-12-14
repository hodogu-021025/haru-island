package com.haruisland.chat.domain;

import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 경고 한 건 (specs/admin.md "경고"). 신고 처리에서 "경고"를 고를 때만 생긴다.
 *
 * <p>알림 기능(3순위)이 생기기 전에는 로그인 후 첫 화면 배너로 보여 주고, 사용자가 확인을 눌러야 사라진다. 경고가 몇 번 쌓이면 정지인지는 설정값이라
 * 여기 두지 않는다.
 */
@Entity
@Table(name = "warnings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Warning extends BaseTimeEntity {

    /** 사유 최대 길이. DB 컬럼(VARCHAR(500))과 맞춘다. */
    public static final int REASON_MAX_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 경고를 받은 회원. */
    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    /** 이 경고가 나온 신고. 한 신고로 경고는 한 번만 준다 (DB unique). */
    @Column(name = "report_id", nullable = false, updatable = false)
    private Long reportId;

    /** 관리자가 쓴 사유. 배너로 사용자에게 그대로 보여 준다. */
    @Column(nullable = false, length = REASON_MAX_LENGTH, updatable = false)
    private String reason;

    /** 사용자가 배너에서 확인을 누른 시각. 아직 안 눌렀으면 null. */
    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    private Warning(Long userId, Long reportId, String reason) {
        this.userId = Objects.requireNonNull(userId, "userId");
        this.reportId = Objects.requireNonNull(reportId, "reportId");
        this.reason = Objects.requireNonNull(reason, "reason").strip();
    }

    /** 신고를 처리하면서 경고를 준다. 사유는 앞뒤 공백을 빼고 저장한다 (길이 검사는 요청 DTO에서 한다). */
    public static Warning give(Long userId, Long reportId, String reason) {
        return new Warning(userId, reportId, reason);
    }

    /**
     * 그 사람의 경고인지. 남의 경고를 확인하려는 요청을 <b>없는 경고와 같은 404</b>로 돌려보내는 데 쓴다 (403으로 나누면 번호를
     * 바꿔 가며 남이 경고를 받았는지 알아낼 수 있다).
     */
    public boolean isOwnedBy(Long candidate) {
        return userId.equals(candidate);
    }

    public boolean isConfirmed() {
        return confirmedAt != null;
    }

    /**
     * 사용자가 배너에서 확인을 누른다. 이미 확인한 경고면 아무것도 하지 않는다.
     *
     * <p>{@link Report#resolve}와 달리 예외를 던지지 않는다. 배너를 두 번 누르거나 탭 두 개에서 누르는 것은 흔한 일이고, 결과도 같기 때문이다.
     */
    public void confirm(Instant now) {
        if (!isConfirmed()) {
            this.confirmedAt = Objects.requireNonNull(now, "now");
        }
    }
}
