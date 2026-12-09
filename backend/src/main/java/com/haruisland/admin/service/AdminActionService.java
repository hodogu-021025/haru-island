package com.haruisland.admin.service;

import com.haruisland.admin.domain.AdminAction;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import com.haruisland.admin.dto.AdminActionListResponse;
import com.haruisland.admin.dto.AdminActionResponse;
import com.haruisland.admin.repository.AdminActionRepository;
import com.haruisland.admin.repository.AdminUserRepository;
import com.haruisland.auth.domain.User;
import com.haruisland.common.error.BusinessException;
import com.haruisland.common.error.CommonErrorCode;
import com.haruisland.common.time.AppTime;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 조치 이력 남기기와 조회 (specs/admin.md "조치 이력"). */
@Service
@RequiredArgsConstructor
public class AdminActionService {

    private final AdminActionRepository actionRepository;
    private final AdminUserRepository userRepository;
    private final AppTime appTime;

    /**
     * 조치를 남긴다. 부르는 쪽의 트랜잭션에 함께 들어가서, 조치가 롤백되면 기록도 남지 않는다. 트랜잭션 밖에서 부르면 혼자 커밋되지 않고 {@code IllegalTransactionStateException}이 난다 ({@code MANDATORY}).
     *
     * @param reason 사유. 비었으면 null로, 500글자가 넘으면 잘라서 남긴다
     * @return 남긴 조치의 id
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Long record(
            Long adminId, AdminActionType actionType, AdminTargetType targetType, Long targetId, String reason) {
        return actionRepository
                .save(AdminAction.of(adminId, actionType, targetType, targetId, reason))
                .getId();
    }

    /**
     * 조치 이력을 최근 것부터 {@code size}개 준다. 날짜는 한국 날짜이고 {@code to}는 포함하지 않는다. {@code to}가 {@code from}보다
     * 늦지 않으면 {@code 400 INVALID_INPUT} (일정 기간 조회와 같은 규칙).
     *
     * @param targetUserId 이 회원이 대상인 조치만 (회원 상세 화면)
     */
    @Transactional(readOnly = true)
    public AdminActionListResponse list(
            Long adminId,
            AdminActionType type,
            Long targetUserId,
            LocalDate from,
            LocalDate to,
            Long before,
            int size) {
        if (from != null && to != null && !to.isAfter(from)) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "끝 날짜는 시작 날짜보다 늦어야 합니다");
        }
        List<AdminAction> rows = actionRepository.findBy(
                AdminActionRepository.matching(
                        adminId,
                        type,
                        targetUserId,
                        from == null ? null : appTime.startOfDay(from),
                        to == null ? null : appTime.startOfDay(to),
                        before),
                query -> query.sortBy(Sort.by(Sort.Direction.DESC, "id"))
                        .limit(size + 1)
                        .all());
        boolean hasMore = rows.size() > size;
        List<AdminAction> page = hasMore ? rows.subList(0, size) : rows;

        Map<Long, User> users = usersOf(page);
        List<AdminActionResponse> items = page.stream()
                .map(action -> new AdminActionResponse(
                        action.getId(),
                        action.getCreatedAt(),
                        action.getAdminId(),
                        nameOf(users.get(action.getAdminId())),
                        action.getActionType(),
                        action.getTargetType(),
                        action.getTargetId(),
                        action.getTargetType() == AdminTargetType.USER ? nameOf(users.get(action.getTargetId())) : null,
                        action.getReason()))
                .toList();
        return new AdminActionListResponse(items, hasMore);
    }

    /** 관리자와 회원 대상의 이름을 한 번에 읽는다 (행마다 조회하지 않게). */
    private Map<Long, User> usersOf(List<AdminAction> actions) {
        Set<Long> ids = new HashSet<>();
        for (AdminAction action : actions) {
            ids.add(action.getAdminId());
            if (action.getTargetType() == AdminTargetType.USER && action.getTargetId() != null) {
                ids.add(action.getTargetId());
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllByIdIn(ids).stream().collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private static String nameOf(User user) {
        return user == null ? null : user.displayName();
    }
}
