package com.haruisland.admin.domain;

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
 * 관리자가 쓴 공지 한 건. 지우면 행을 남기고 지운 표시만 한다 ({@link #delete}). 지운 공지는 사용자에게 보이지 않는다.
 *
 * <p>내용은 일반 텍스트로만 보여 주고 HTML로 그리지 않는다 (관리자 계정이 털려도 공지로 스크립트를 심지 못하게).
 */
@Entity
@Table(name = "notices")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notice extends BaseTimeEntity {

    /** 제목 최대 길이. DB 컬럼(VARCHAR(100))과 맞춘다. */
    public static final int TITLE_MAX_LENGTH = 100;

    /** 내용 최대 길이. DB 컬럼(VARCHAR(5000))과 맞춘다. */
    public static final int CONTENT_MAX_LENGTH = 5000;

    /** 상단에 고정할 수 있는 공지 수. 많으면 고정의 의미가 없어진다. */
    public static final int MAX_PINNED = 3;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = TITLE_MAX_LENGTH)
    private String title;

    @Column(nullable = false, length = CONTENT_MAX_LENGTH)
    private String content;

    @Column(nullable = false)
    private boolean pinned;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "deleted_by")
    private Long deletedBy;

    private Notice(Long createdBy) {
        this.createdBy = Objects.requireNonNull(createdBy, "createdBy");
    }

    /** 새 공지. 제목·내용은 앞뒤 공백을 빼고 저장한다 (길이 검사는 요청 DTO에서 한다). */
    public static Notice write(Long adminId, String title, String content, boolean pinned) {
        Notice notice = new Notice(adminId);
        notice.rewrite(title, content, pinned);
        return notice;
    }

    /** 제목·내용·고정 여부를 덮어쓴다. */
    public void rewrite(String title, String content, boolean pinned) {
        this.title = Objects.requireNonNull(title, "title").strip();
        this.content = Objects.requireNonNull(content, "content").strip();
        this.pinned = pinned;
    }

    /** 지운 표시를 한다. 고정도 함께 푼다. */
    public void delete(Long adminId, Instant now) {
        this.deletedBy = Objects.requireNonNull(adminId, "adminId");
        this.deletedAt = Objects.requireNonNull(now, "now");
        this.pinned = false;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }
}
