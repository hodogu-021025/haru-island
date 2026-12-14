package com.haruisland.island.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 초대 링크 토큰 (specs/island.md "초대 링크 주의점").
 *
 * <p>256비트 무작위 값을 base64url(패딩 없음, 43자)로 적는다. {@code .}이 들어가지 않아 CloudFront가 파일 요청으로 보지 않는다. DB에는
 * SHA-256 해시만 저장한다. 토큰 자체가 추측할 수 없는 값이라 솔트 없이 해시해도 된다.
 */
public record InviteLinkToken(String value) {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int BYTES = 32;

    public static InviteLinkToken generate() {
        byte[] bytes = new byte[BYTES];
        RANDOM.nextBytes(bytes);
        return new InviteLinkToken(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    public String hash() {
        return hashOf(value);
    }

    public static String hashOf(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 쓸 수 없습니다", e);
        }
    }

    @Override
    public String toString() {
        return "InviteLinkToken[***]"; // 로그에 토큰 원문이 남지 않게
    }
}
