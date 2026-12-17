package com.haruisland.media.client;

import com.haruisland.media.config.LiveKitProperties;
import com.haruisland.media.service.LiveKitTokenIssuer;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * LiveKit 서버 API를 부른다 (specs/media.md "토큰 발급", "남은 사람 정리"). 방에서 내보내기, 열린 방 목록, 방의 참가자 목록.
 *
 * <p>LiveKit 서버 API는 Twirp(HTTP POST + JSON)다: {@code POST {주소}/twirp/livekit.RoomService/{메서드}}, 헤더
 * {@code Authorization: Bearer {그 일에 맞는 권한의 토큰}}. SDK의 {@code RoomServiceClient}와 같은 요청을 보내되, SDK를 넣지
 * 않으려고(Gemini의 okhttp 버전이 바뀜) 직접 만든다.
 *
 * <p>브라우저가 쓰는 주소는 {@code wss://}라서 서버 API는 같은 호스트의 {@code https://}로 부른다 ({@code ws://}는 {@code http://}).
 */
@Slf4j
@Component
public class LiveKitRoomClient {

    static final String REMOVE_PARTICIPANT_PATH = "/twirp/livekit.RoomService/RemoveParticipant";
    static final String LIST_ROOMS_PATH = "/twirp/livekit.RoomService/ListRooms";
    static final String LIST_PARTICIPANTS_PATH = "/twirp/livekit.RoomService/ListParticipants";

    /** LiveKit이 늦어도 내보내기 스레드가 오래 묶이지 않게 짧게 둔다. 실패하면 로그만 남긴다. */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);

    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    private final LiveKitProperties properties;
    private final LiveKitTokenIssuer tokenIssuer;
    private final RestClient restClient;

    @Autowired
    public LiveKitRoomClient(LiveKitProperties properties, LiveKitTokenIssuer tokenIssuer) {
        this(properties, tokenIssuer, RestClient.builder().requestFactory(requestFactory()));
    }

    LiveKitRoomClient(LiveKitProperties properties, LiveKitTokenIssuer tokenIssuer, RestClient.Builder builder) {
        this.properties = properties;
        this.tokenIssuer = tokenIssuer;
        this.restClient = builder.build();
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        HttpClient httpClient =
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return requestFactory;
    }

    /**
     * 그 사람을 그 방에서 내보낸다. 실패해도 예외를 밖으로 던지지 않는다 (퇴장은 이미 끝났고 되돌릴 것이 없다).
     *
     * <ul>
     *   <li>방에 없음(404 {@code not_found}): 음성·화상을 켜지 않은 사람이 대부분이라 가장 흔하다. 아무 로그도 남기지 않는다.
     *   <li>그 밖의 실패·시간 초과: WARN 로그만 남긴다.
     *   <li>LiveKit 설정이 없으면 아무것도 하지 않는다.
     * </ul>
     */
    public void removeParticipant(String roomName, Long userId) {
        if (!tokenIssuer.isReady()) {
            return;
        }
        try {
            restClient
                    .post()
                    .uri(apiBaseUrl(properties.url()) + REMOVE_PARTICIPANT_PATH)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenIssuer.issueRoomAdmin(roomName))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("room", roomName, "identity", String.valueOf(userId)))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // 이미 방에 없다. 할 일이 없다.
        } catch (RestClientException e) {
            log.warn("LiveKit 방에서 내보내지 못했습니다 (room={}, userId={})", roomName, userId, e);
        }
    }

    /**
     * 이 LiveKit 프로젝트에 지금 열린 방 전부. 본문 {@code {}}(이름으로 거르지 않음), 헤더는 {@code roomList} 토큰.
     *
     * @throws IllegalStateException LiveKit 설정이 없음 ({@link LiveKitTokenIssuer#isReady}를 먼저 본다)
     * @throws RestClientException LiveKit이 실패했거나 응답하지 않음. 부르는 쪽이 이번 차례를 건너뛴다
     */
    public List<LiveKitRoom> listRooms() {
        ListRoomsResponse response = restClient
                .post()
                .uri(apiBaseUrl(properties.url()) + LIST_ROOMS_PATH)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenIssuer.issueRoomList())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of())
                .retrieve()
                .body(ListRoomsResponse.class);
        return response == null || response.rooms() == null ? List.of() : response.rooms();
    }

    /**
     * 그 방에 지금 있는 참가자 전부. 본문 {@code {"room"}}, 헤더는 그 방의 {@code roomAdmin} 토큰. 그 사이 방이 닫혔으면(404) 빈 목록.
     *
     * @throws IllegalStateException LiveKit 설정이 없음 ({@link LiveKitTokenIssuer#isReady}를 먼저 본다)
     * @throws RestClientException LiveKit이 실패했거나 응답하지 않음
     */
    public List<LiveKitParticipant> listParticipants(String roomName) {
        try {
            ListParticipantsResponse response = restClient
                    .post()
                    .uri(apiBaseUrl(properties.url()) + LIST_PARTICIPANTS_PATH)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenIssuer.issueRoomAdmin(roomName))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("room", roomName))
                    .retrieve()
                    .body(ListParticipantsResponse.class);
            return response == null || response.participants() == null ? List.of() : response.participants();
        } catch (HttpClientErrorException.NotFound e) {
            return List.of();
        }
    }

    private record ListRoomsResponse(List<LiveKitRoom> rooms) {}

    private record ListParticipantsResponse(List<LiveKitParticipant> participants) {}

    /** {@code wss://host} → {@code https://host}, {@code ws://host} → {@code http://host}. 끝의 {@code /}는 뺀다. */
    static String apiBaseUrl(String url) {
        String base = url.strip();
        if (base.startsWith("wss://")) {
            base = "https://" + base.substring("wss://".length());
        } else if (base.startsWith("ws://")) {
            base = "http://" + base.substring("ws://".length());
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }
}
