package mini_project_group6.office_space_reservation.domain.room.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;

@Getter
@NoArgsConstructor
public class RoomUpdateRequest {

    @Size(max = 100)
    @Pattern(regexp = "(?s).*\\S.*")
    private String name;

    private Integer floor;

    private RoomType roomType;

    @Positive private Integer capacity;

    @PositiveOrZero
    @Digits(integer = 10, fraction = 2)
    private BigDecimal pricePer30min;

    private List<String> facilities;

    private String description;
}
