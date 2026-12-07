package com.haruisland.admin.repository;

import com.haruisland.admin.domain.AdminAction;
import com.haruisland.admin.domain.AdminActionType;
import com.haruisland.admin.domain.AdminTargetType;
import java.time.Instant;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** 조치 이력. 남기기와 조회만 한다 (지우거나 바꾸는 메서드를 만들지 않는다). */
public interface AdminActionRepository extends JpaRepository<AdminAction, Long>, JpaSpecificationExecutor<AdminAction> {

    /** 조회 조건. 비어 있는 값은 거르지 않는다. 시각은 {@code from} 이상, {@code to} 미만. */
    static Specification<AdminAction> matching(
            Long adminId, AdminActionType type, Long targetUserId, Instant from, Instant to, Long beforeId) {
        Specification<AdminAction> spec = (root, query, cb) -> cb.conjunction();
        if (adminId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("adminId"), adminId));
        }
        if (type != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("actionType"), type));
        }
        if (targetUserId != null) {
            spec = spec.and((root, query, cb) -> cb.and(
                    cb.equal(root.get("targetType"), AdminTargetType.USER),
                    cb.equal(root.get("targetId"), targetUserId)));
        }
        if (from != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from));
        }
        if (to != null) {
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("createdAt"), to));
        }
        if (beforeId != null) {
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("id"), beforeId));
        }
        return spec;
    }
}
