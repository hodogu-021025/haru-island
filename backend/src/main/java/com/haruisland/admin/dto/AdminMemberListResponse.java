package com.haruisland.admin.dto;

import java.util.List;

/** 회원 목록, 최근 가입한 회원부터. 다음 쪽은 마지막 항목의 id를 {@code before}로 넘겨 받는다. */
public record AdminMemberListResponse(List<AdminMemberResponse> items, boolean hasMore) {}
