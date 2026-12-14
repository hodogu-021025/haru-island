package com.haruisland.calendar.domain;

import com.haruisland.auth.domain.User;
import com.haruisland.common.jpa.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 여행의 장소 하나. 몇째 날({@code dayNumber}, 1부터)과 그 날 안의 순서({@code position}, 0부터)로 자리를 정한다.
 *
 * <p>이름·주소는 사용자가 고른 카카오 검색 결과를 브라우저가 보낸 값이라 사용자 입력처럼 다룬다 (앞뒤 공백 제거, 길이 제한).
 */
@Entity
@Table(name = "trip_places")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TripPlace extends BaseTimeEntity {

    public static final int KAKAO_PLACE_ID_MAX_LENGTH = 20;
    public static final int NAME_MAX_LENGTH = 100;
    public static final int ADDRESS_MAX_LENGTH = 200;
    public static final int MEMO_MAX_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false, updatable = false)
    private Long tripId;

    @Column(name = "day_number", nullable = false)
    private int dayNumber;

    @Column(nullable = false)
    private int position;

    @Column(name = "kakao_place_id", nullable = false, updatable = false, length = KAKAO_PLACE_ID_MAX_LENGTH)
    private String kakaoPlaceId;

    @Column(nullable = false, updatable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Column(updatable = false, length = ADDRESS_MAX_LENGTH)
    private String address;

    @Column(nullable = false, updatable = false)
    private double latitude;

    @Column(nullable = false, updatable = false)
    private double longitude;

    @Column(length = MEMO_MAX_LENGTH)
    private String memo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "added_by", nullable = false, updatable = false)
    private User addedBy;

    /** 그 날의 맨 뒤({@code position})에 담는다. */
    public static TripPlace add(
            Long tripId,
            int dayNumber,
            int position,
            String kakaoPlaceId,
            String name,
            String address,
            double latitude,
            double longitude,
            String memo,
            User addedBy) {
        TripPlace place = new TripPlace();
        place.tripId = Objects.requireNonNull(tripId, "tripId");
        place.dayNumber = dayNumber;
        place.position = position;
        place.kakaoPlaceId = Objects.requireNonNull(kakaoPlaceId, "kakaoPlaceId");
        place.name = Objects.requireNonNull(normalize(name), "name");
        place.address = normalize(address);
        place.latitude = latitude;
        place.longitude = longitude;
        place.memo = normalize(memo);
        place.addedBy = Objects.requireNonNull(addedBy, "addedBy");
        return place;
    }

    /** 자리를 옮긴다 (다른 날로 옮기기, 순서 바꾸기, 앞 장소가 빠져 당겨지기). */
    public void placeAt(int dayNumber, int position) {
        this.dayNumber = dayNumber;
        this.position = position;
    }

    /** 메모를 고친다. 비우면(공백뿐이면) 메모가 없어진다. */
    public void changeMemo(String memo) {
        this.memo = normalize(memo);
    }

    /** 저장할 모양: 앞뒤 공백을 빼고, 비었으면 {@code null}. */
    public static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
