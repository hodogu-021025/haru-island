package com.haruisland.common.ratelimit;

/**
 * 설계 문서에 정해진 호출 제한 규칙 모음. 숫자를 바꿀 때는 여기 한 곳만 고칩니다.
 *
 * <p>여기 없는 규칙은 각 기능에서 {@link RateLimitRule#perMinute}로 만들어 써도 되지만, 이름이 겹치지 않게 기능 이름을 앞에
 * 붙입니다 (예: {@code ai-draft}).
 */
public final class RateLimitRules {

    // 인증 없이 호출되는 API: IP당 1분 20회 (auth-design.md)
    public static final RateLimitRule CHECK_NICKNAME = RateLimitRule.perMinute("check-nickname", 20);
    public static final RateLimitRule SIGNUP = RateLimitRule.perMinute("signup", 20);
    public static final RateLimitRule OAUTH_SIGNUP = RateLimitRule.perMinute("oauth-signup", 20);
    public static final RateLimitRule LOGIN = RateLimitRule.perMinute("login", 20);

    // 초대 링크 정보 조회: IP당 (architecture.md ⑥ 섬과 멤버)
    public static final RateLimitRule INVITE_LINK_LOOKUP = RateLimitRule.perMinute("invite-link", 20);

    // 신고·문의 작성: 사용자당 1시간 10건 (architecture.md ⑧ 관리자)
    public static final RateLimitRule REPORT = RateLimitRule.perHour("report", 10);
    public static final RateLimitRule INQUIRY = RateLimitRule.perHour("inquiry", 10);

    private RateLimitRules() {}
}
