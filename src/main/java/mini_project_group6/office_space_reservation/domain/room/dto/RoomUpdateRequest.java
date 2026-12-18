package mini_project_group6.office_space_reservation.domain.room.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;

@Getter
@NoArgsConstructor
public class RoomUpdateRequest {

    @Size(max = 100, message = "공간 이름은 100자 이하여야 합니다.")
    @Pattern(regexp = "(?s).*\\S.*", message = "공간 이름은 공백만 입력할 수 없습니다.")
    private String name;

    private Integer floor;

    private RoomType roomType;

    @Positive(message = "수용 인원은 1명 이상이어야 합니다.")
    private Integer capacity;

    @PositiveOrZero(message = "30분당 이용 요금은 0원 이상이어야 합니다.")
    @Digits(integer = 10, fraction = 2, message = "30분당 이용 요금은 10자리 이하여야 합니다.")
    private Long pricePer30min;

    private List<String> facilities;

    private String description;
}
