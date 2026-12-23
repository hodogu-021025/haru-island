package com.haruisland.admin.dto;

import java.util.List;

/** 현재 접속자 목록. 서버 메모리에서 읽으므로 쪽을 나누지 않는다 (specs/admin.md "현재 접속자"). */
public record AdminSessionListResponse(List<AdminSessionResponse> items) {}
