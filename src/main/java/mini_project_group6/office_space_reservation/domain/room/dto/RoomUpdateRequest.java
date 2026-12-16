package mini_project_group6.office_space_reservation.domain.room.dto;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;

@Getter
@NoArgsConstructor
public class RoomUpdateRequest {

    private RoomType roomType; // 공간 유형

    @Positive private Integer capacity; // 최대 수용 인원

    @PositiveOrZero private Integer price; // 이용 요금
}
