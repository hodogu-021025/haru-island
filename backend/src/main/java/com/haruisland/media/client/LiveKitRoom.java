package com.haruisland.media.client;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * LiveKit의 열린 방 하나 ({@code ListRooms} 응답의 {@code rooms[]}). 쓰는 필드만 받는다.
 *
 * <p>LiveKit 서버(Twirp)는 JSON 이름을 proto 이름 그대로({@code num_participants}) 보낸다. 설정에 따라 camelCase로 올 수도 있어 둘 다
 * 받는다. 0인 값은 응답에서 빠질 수 있다: Jackson은 없는 값을 {@code int}에 넣지 못하므로 {@code Integer}로 받고 0으로 바꾼다.
 *
 * @param name 방 이름 (예: {@code island-9})
 * @param numParticipants 지금 방에 있는 참가자 수. 응답에 없으면 0
 */
public record LiveKitRoom(
        String name,

        @JsonProperty("num_participants") @JsonAlias("numParticipants")
        Integer numParticipants) {

    public LiveKitRoom {
        numParticipants = numParticipants == null ? 0 : numParticipants;
    }
}
