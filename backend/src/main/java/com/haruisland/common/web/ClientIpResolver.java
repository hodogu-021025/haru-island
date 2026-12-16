package com.haruisland.common.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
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
 *   <li>IPv6는 주소 하나가 아니라 앞 64비트({@code /64})를 돌려줍니다. 통신사는 가입자에게 /64를 통째로 주므로, 한 사람이 그 안에서
 *       주소를 바꿔 가며 IP당 제한을 계속 피할 수 있습니다. 주소마다 따로 세면 제한 키도 끝없이 생깁니다.
 * </ul>
 */
@Slf4j
@Component
public class ClientIpResolver {

    public static final String VIEWER_ADDRESS_HEADER = "CloudFront-Viewer-Address";

    /** 원본 비밀 헤더 검사 필터가 통과한 요청에 넣는 속성 이름 */
    public static final String TRUSTED_PROXY_ATTRIBUTE = ClientIpResolver.class.getName() + ".TRUSTED_PROXY";

    private static final Pattern IPV4 = Pattern.compile(
            "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}" + "(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$");
    private static final Pattern IPV6_CHARS = Pattern.compile("^[0-9a-fA-F:.]{2,45}$");

    /** CloudFront를 거친 요청인데 사용자 IP 헤더가 없다고 이미 알렸는지. 요청마다 남기면 로그가 넘친다. */
    private final AtomicBoolean warnedMissingHeader = new AtomicBoolean();

    public String resolve(HttpServletRequest request) {
        if (Boolean.TRUE.equals(request.getAttribute(TRUSTED_PROXY_ATTRIBUTE))) {
            String ip = parseViewerAddress(request.getHeader(VIEWER_ADDRESS_HEADER));
            if (ip != null) {
                return network(ip);
            }
            // 여기로 오면 모든 사용자가 CloudFront 서버 IP 하나로 세어져 IP당 제한을 나눠 쓴다 (정상 사용자도 429).
            if (warnedMissingHeader.compareAndSet(false, true)) {
                log.warn(
                        "{} 헤더가 없거나 IP 형식이 아님. CloudFront 원본 요청 정책이 이 헤더를 넘기는지 확인하세요 (이 경고는 한 번만 남깁니다)",
                        VIEWER_ADDRESS_HEADER);
            }
        }
        return request.getRemoteAddr();
    }

    /**
     * 제한을 셀 단위. IPv4는 그대로, IPv6는 앞 64비트만 남긴 {@code "2001:db8:0:1::/64"} 모양.
     *
     * <p>{@code ::ffff:203.0.113.7}처럼 IPv4를 감싼 IPv6는 Java가 IPv4로 읽으므로 IPv4 주소 그대로 돌려줍니다.
     */
    static String network(String ip) {
        if (!ip.contains(":")) {
            return ip;
        }
        try {
            InetAddress address = InetAddress.getByName(ip);
            if (!(address instanceof Inet6Address)) {
                return address.getHostAddress();
            }
            byte[] bytes = address.getAddress();
            StringBuilder prefix = new StringBuilder();
            for (int i = 0; i < 8; i += 2) {
                prefix.append(Integer.toHexString(((bytes[i] & 0xff) << 8) | (bytes[i + 1] & 0xff)))
                        .append(':');
            }
            return prefix.append(":/64").toString();
        } catch (UnknownHostException e) {
            // parseViewerAddress가 IP 형식인 것만 넘기므로 오지 않는다.
            return ip;
        }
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
