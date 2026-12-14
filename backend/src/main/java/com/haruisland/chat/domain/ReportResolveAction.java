package com.haruisland.chat.domain;

/** 관리자가 신고를 처리하는 방법 (specs/admin.md "처리: 기각 / 경고 / 정지"). */
public enum ReportResolveAction {
    /** 기각. 대상에게는 아무 일도 생기지 않는다 */
    DISMISS(ReportStatus.DISMISSED),
    /** 경고를 준다. 경고가 설정값에 닿으면 자동으로 정지까지 간다 */
    WARN(ReportStatus.WARNED),
    /** 바로 정지시킨다. 기간은 요청에 담아 보낸다 */
    SUSPEND(ReportStatus.SUSPENDED);

    private final ReportStatus result;

    ReportResolveAction(ReportStatus result) {
        this.result = result;
    }

    /** 이 처리를 마쳤을 때 신고가 가질 상태. */
    public ReportStatus result() {
        return result;
    }

    /** 대상 회원에게 실제로 조치가 가는지. 기각은 가지 않아 관리자 보호를 보지 않는다. */
    public boolean touchesUser() {
        return this != DISMISS;
    }
}
