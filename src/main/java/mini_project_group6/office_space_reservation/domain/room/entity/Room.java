package mini_project_group6.office_space_reservation.domain.room.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "rooms")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long roomId;

    // 공간 유형 (1인석, 6인실, 10인실, 20인실)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RoomType roomType;

    // 최대 수용 인원
    @Column(nullable = false)
    private Integer capacity;

    // 이용 요금
    @Column(nullable = false)
    private Integer price;

    public Room(RoomType roomType, Integer capacity, Integer price) {
        this.roomType = roomType;
        this.capacity = capacity;
        this.price = price;
    }

    // 회의실 정보 수정
    public void update(RoomType roomType, Integer capacity, Integer price) {
        if (roomType != null) {
            this.roomType = roomType;
        }

        if (capacity != null) {
            this.capacity = capacity;
        }

        if (price != null) {
            this.price = price;
        }
    }
}
