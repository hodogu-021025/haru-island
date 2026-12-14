package com.haruisland.admin.service;

import com.haruisland.admin.dto.AdminMemberDetailResponse;
import com.haruisland.admin.dto.AdminMemberListResponse;
import com.haruisland.admin.dto.AdminMemberResponse;
import com.haruisland.admin.repository.AdminUserRepository;
import com.haruisland.auth.domain.User;
import com.haruisland.auth.domain.UserStatus;
import com.haruisland.chat.ChatFacade;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.island.IslandFacade;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 회원 검색·상세 (specs/admin.md "계정 관리"). 회원을 읽기만 한다. */
@Service
@RequiredArgsConstructor
public class AdminMemberService {

    private final AdminUserRepository userRepository;
    private final IslandFacade islandFacade;
    private final ChatFacade chatFacade;

    /**
     * 회원을 최근 가입한 순서로 {@code size}명 준다.
     *
     * @param query 닉네임 일부 (대소문자 무시). 숫자만이면 회원 번호가 같은 회원도 찾는다. 비었으면 거르지 않음
     */
    @Transactional(readOnly = true)
    public AdminMemberListResponse search(String query, UserStatus status, Long before, int size) {
        String keyword = query == null ? "" : query.strip();
        String pattern = keyword.isEmpty() ? null : "%" + escapeLike(keyword.toLowerCase(Locale.ROOT)) + "%";
        Long exactId = parseId(keyword);

        List<User> rows = userRepository.search(pattern, exactId, status, before, Limit.of(size + 1));
        boolean hasMore = rows.size() > size;
        List<AdminMemberResponse> items = (hasMore ? rows.subList(0, size) : rows)
                .stream()
                        .map(user -> new AdminMemberResponse(
                                user.getId(),
                                user.displayName(),
                                user.getRole(),
                                user.getStatus(),
                                user.getSuspendedUntil(),
                                user.getCreatedAt()))
                        .toList();
        return new AdminMemberListResponse(items, hasMore);
    }

    /** 회원 상세. 없는 회원이면 {@code 404 NOT_FOUND}. */
    @Transactional(readOnly = true)
    public AdminMemberDetailResponse detail(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        return new AdminMemberDetailResponse(
                user.getId(),
                user.displayName(),
                user.getRole(),
                user.getStatus(),
                user.getSuspendedUntil(),
                user.getCreatedAt(),
                user.getWithdrawnAt(),
                chatFacade.countWarnings(userId),
                islandFacade.countIslandsOf(userId));
    }

    /** LIKE의 특수 문자({@code \ % _})를 글자 그대로 찾게 바꾼다. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** 숫자만으로 된 검색어면 회원 번호로 본다. 너무 길면(long 범위 밖) 번호로 보지 않는다. */
    private static Long parseId(String keyword) {
        if (keyword.isEmpty() || keyword.length() > 18 || !keyword.chars().allMatch(Character::isDigit)) {
            return null;
        }
        return Long.parseLong(keyword);
    }
}
