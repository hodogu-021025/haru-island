package com.haruisland.common.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 요청한 사용자의 IP를 꺼냅니다. 호출 제한과 로그인 실패 제한이 모두 이 클래스를 씁니다.
 *
 * <ul>
 *   <li>배포 환경에서는 {@code getRemoteAddr()}가 CloudFront 서버 IP라서, CloudFront가 붙이는 {@code
 *       CloudFront-Viewer-Address}({@code IP:포트})의 IP를 씁니다.
 *   <li>이 헤더는 <b>원본 비밀 헤더 검사를 통과한 요청에서만</b> 믿습니다. 검사 필터가 요청 속성 {@link
 *       #TRUSTED_PROXY_ATTRIBUTE}를 {@code true}로 넣어 줍니다. 로컬(Vite proxy)처럼 속성이 없으면 {@code
 *       getRemoteAddr()}를 씁니다.
 *   <li>{@code X-Forwarded-For}는 사용자가 마음대로 넣을 수 있어서 쓰지 않습니다.
 * </ul>
 */
@Component
public class ClientIpResolver {

    public static final String VIEWER_ADDRESS_HEADER = "CloudFront-Viewer-Address";

    /** 원본 비밀 헤더 검사 필터가 통과한 요청에 넣는 속성 이름 */
    public static final String TRUSTED_PROXY_ATTRIBUTE = ClientIpResolver.class.getName() + ".TRUSTED_PROXY";

    private static final Pattern IPV4 = Pattern.compile(
            "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}" + "(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$");
    private static final Pattern IPV6_CHARS = Pattern.compile("^[0-9a-fA-F:.]{2,45}$");

    public String resolve(HttpServletRequest request) {
        if (Boolean.TRUE.equals(request.getAttribute(TRUSTED_PROXY_ATTRIBUTE))) {
            String ip = parseViewerAddress(request.getHeader(VIEWER_ADDRESS_HEADER));
            if (ip != null) {
                return ip;
            }
        }
        return request.getRemoteAddr();
    }

    /**
     * {@code "203.0.113.7:46532"} → {@code "203.0.113.7"}, {@code "2001:db8::1:46532"} → {@code "2001:db8::1"}.
     *
     * <p>포트는 요청마다 바뀌므로 반드시 떼어 냅니다. IPv6에도 {@code :}가 있어서 <b>마지막</b> {@code :}에서 자릅니다. IP
     * 형식이 아니면 null.
     */
    static String parseViewerAddress(String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return null;
        }
        int lastColon = headerValue.lastIndexOf(':');
        if (lastColon <= 0) {
            return null;
        }
        String ip = headerValue.substring(0, lastColon).trim();
        if (ip.startsWith("[") && ip.endsWith("]")) {
            ip = ip.substring(1, ip.length() - 1);
        }
        return isIpLiteral(ip) ? ip : null;
    }

    private static boolean isIpLiteral(String value) {
        if (IPV4.matcher(value).matches()) {
            return true;
        }
        // ':'가 들어 있고 16진수·':'·'.'만 있으면 IPv6 리터럴로만 해석되므로 DNS 조회가 일어나지 않음
        if (value.contains(":") && IPV6_CHARS.matcher(value).matches()) {
            try {
                InetAddress.getByName(value);
                return true;
            } catch (UnknownHostException e) {
                return false;
            }
        }
        return false;
    }
}
