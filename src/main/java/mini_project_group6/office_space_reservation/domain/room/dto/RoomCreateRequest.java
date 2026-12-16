package mini_project_group6.office_space_reservation.domain.room.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;

@Getter
@NoArgsConstructor
public class RoomCreateRequest {

    @NotNull RoomType roomType; // 1인석, 6인실, 10인실, 20인실 구분

    @NotNull @Positive private Integer capacity; // 최대 수용 인원

    @NotNull @PositiveOrZero private Integer price; // 이용 요금
}
