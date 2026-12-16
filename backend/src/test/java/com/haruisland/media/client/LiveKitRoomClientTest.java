package com.haruisland.media.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.haruisland.common.time.AppTime;
import com.haruisland.media.config.LiveKitProperties;
import com.haruisland.media.service.LiveKitTokenIssuer;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** LiveKit 서버 API 요청: 방에서 내보내기, 방 목록, 참가자 목록 (specs/media.md). LiveKit 대신 가짜 HTTP 서버로 받은 요청을 확인한다. */
class LiveKitRoomClientTest {

    private static final String SECRET = "test-livekit-secret-0123456789-abcdefghij";
    /** 공식 SDK(RoomService.kt)의 경로를 글자 그대로 적는다. 코드의 상수를 쓰면 오타를 잡지 못한다. */
    private static final String ENDPOINT = "https://test.livekit.invalid/twirp/livekit.RoomService/RemoveParticipant";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();

    @Test
    @DisplayName("wss 주소의 https로 방 이름과 회원 번호를 보내고, 그 방 하나의 관리 권한 토큰을 붙인다")
    void sendsRemoveParticipant() {
        server.expect(requestTo(ENDPOINT))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"room\":\"island-4\",\"identity\":\"7\"}", true))
                .andExpect(request -> {
                    String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
                    assertThat(header).startsWith("Bearer ");
                    Claims claims = parse(header.substring("Bearer ".length()));
                    assertThat(claims.getIssuer()).isEqualTo("test-livekit-key");
                    assertThat(claims.getSubject()).isNull();
                    assertThat(claims.get("video", Map.class))
                            .containsExactlyInAnyOrderEntriesOf(Map.of("room", "island-4", "roomAdmin", true));
                })
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        client("wss://test.livekit.invalid/").removeParticipant("island-4", 7L);

        server.verify();
    }

    @Test
    @DisplayName("이미 방에 없으면(404) 조용히 넘어간다")
    void ignoresNotFound() {
        server.expect(requestTo(ENDPOINT))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"not_found\",\"msg\":\"participant not found\"}"));

        client("wss://test.livekit.invalid").removeParticipant("island-4", 7L);

        server.verify();
    }

    @Test
    @DisplayName("LiveKit이 실패해도 예외를 밖으로 던지지 않는다 (퇴장은 이미 끝남)")
    void swallowsServerError() {
        server.expect(requestTo(ENDPOINT)).andRespond(withServerError());

        client("wss://test.livekit.invalid").removeParticipant("island-4", 7L);

        server.verify();
    }

    @Test
    @DisplayName("LiveKit 설정이 없으면 요청을 보내지 않는다")
    void skipsWithoutSettings() {
        LiveKitProperties properties = new LiveKitProperties("", "", "", Duration.ofMinutes(10));
        new LiveKitRoomClient(properties, issuer(properties), builder).removeParticipant("island-4", 7L);

        server.verify();
    }

    @Test
    @DisplayName("방 목록: 빈 본문과 방 목록 권한만 있는 토큰을 보내고, proto 이름(num_participants)의 응답을 읽는다")
    void listsRooms() {
        server.expect(requestTo("https://test.livekit.invalid/twirp/livekit.RoomService/ListRooms"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{}", true))
                .andExpect(request -> {
                    Claims claims = parse(bearer(request.getHeaders()));
                    assertThat(claims.getSubject()).isNull();
                    assertThat(claims.get("video", Map.class))
                            .containsExactlyInAnyOrderEntriesOf(Map.of("roomList", true));
                })
                .andRespond(withSuccess("""
                        {"rooms":[
                          {"sid":"RM_a","name":"island-9","num_participants":2,"empty_timeout":300},
                          {"sid":"RM_b","name":"island-4"}
                        ]}""", MediaType.APPLICATION_JSON));

        List<LiveKitRoom> rooms = client("wss://test.livekit.invalid").listRooms();

        assertThat(rooms).containsExactly(new LiveKitRoom("island-9", 2), new LiveKitRoom("island-4", 0));
        server.verify();
    }

    @Test
    @DisplayName("방 목록: camelCase(numParticipants)로 와도 읽고, 방이 하나도 없어 rooms가 빠져도 빈 목록이다")
    void listsRoomsInCamelCaseOrEmpty() {
        server.expect(requestTo("https://test.livekit.invalid/twirp/livekit.RoomService/ListRooms"))
                .andRespond(withSuccess(
                        "{\"rooms\":[{\"name\":\"island-9\",\"numParticipants\":3}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://test.livekit.invalid/twirp/livekit.RoomService/ListRooms"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        LiveKitRoomClient client = client("wss://test.livekit.invalid");

        assertThat(client.listRooms()).containsExactly(new LiveKitRoom("island-9", 3));
        assertThat(client.listRooms()).isEmpty();
        server.verify();
    }

    @Test
    @DisplayName("방 목록: LiveKit이 실패하면 예외를 던진다 (부르는 쪽이 이번 차례를 건너뜀)")
    void listRoomsThrowsOnError() {
        server.expect(requestTo("https://test.livekit.invalid/twirp/livekit.RoomService/ListRooms"))
                .andRespond(withServerError());

        LiveKitRoomClient client = client("wss://test.livekit.invalid");

        assertThatThrownBy(client::listRooms).isInstanceOf(RestClientException.class);
    }

    @Test
    @DisplayName("참가자 목록: 방 이름과 그 방의 관리 권한 토큰을 보내고 identity를 읽는다")
    void listsParticipants() {
        server.expect(requestTo("https://test.livekit.invalid/twirp/livekit.RoomService/ListParticipants"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"room\":\"island-9\"}", true))
                .andExpect(request -> assertThat(
                                parse(bearer(request.getHeaders())).get("video", Map.class))
                        .containsExactlyInAnyOrderEntriesOf(Map.of("room", "island-9", "roomAdmin", true)))
                .andRespond(withSuccess("""
                        {"participants":[
                          {"sid":"PA_a","identity":"9","state":"ACTIVE","joined_at":"1797384900"},
                          {"sid":"PA_b","identity":"10"}
                        ]}""", MediaType.APPLICATION_JSON));

        List<LiveKitParticipant> participants =
                client("wss://test.livekit.invalid").listParticipants("island-9");

        assertThat(participants).containsExactly(new LiveKitParticipant("9"), new LiveKitParticipant("10"));
        server.verify();
    }

    @Test
    @DisplayName("참가자 목록: 그 사이 방이 닫혔으면(404) 빈 목록이다")
    void listParticipantsOfClosedRoom() {
        server.expect(requestTo("https://test.livekit.invalid/twirp/livekit.RoomService/ListParticipants"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"not_found\",\"msg\":\"room not found\"}"));

        assertThat(client("wss://test.livekit.invalid").listParticipants("island-9"))
                .isEmpty();
        server.verify();
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
        "wss://p.livekit.cloud, https://p.livekit.cloud",
        "wss://p.livekit.cloud/, https://p.livekit.cloud",
        "ws://localhost:7880, http://localhost:7880",
        "https://p.livekit.cloud, https://p.livekit.cloud"
    })
    @DisplayName("브라우저 주소를 서버 API 주소로 바꾼다")
    void convertsToApiBaseUrl(String url, String expected) {
        assertThat(LiveKitRoomClient.apiBaseUrl(url)).isEqualTo(expected);
    }

    private LiveKitRoomClient client(String url) {
        LiveKitProperties properties = new LiveKitProperties(url, "test-livekit-key", SECRET, Duration.ofMinutes(10));
        return new LiveKitRoomClient(properties, issuer(properties), builder);
    }

    private static LiveKitTokenIssuer issuer(LiveKitProperties properties) {
        return new LiveKitTokenIssuer(properties, new AppTime(Clock.systemUTC()));
    }

    private static String bearer(HttpHeaders headers) {
        String header = headers.getFirst(HttpHeaders.AUTHORIZATION);
        assertThat(header).startsWith("Bearer ");
        return header.substring("Bearer ".length());
    }

    private static Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
