package mini_project_group6.office_space_reservation.domain.room.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;

@Getter
@AllArgsConstructor
public class RoomResponse {
    private Long roomId; // 회의실 식별용 ID
    private RoomType roomType; // 공간 유형
    private Integer capacity; // 최대 수용 인원
    private Integer price; // 이용 요금
}
