package mini_project_group6.office_space_reservation.domain.room.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
public class RoomCreateRequest {

    @NotBlank
    @Size(max = 100)
    private String name;

    @NotNull private Integer floor;

    @NotNull private RoomType roomType;

    @NotNull @Positive private Integer capacity;

    @NotNull
    @PositiveOrZero
    @Digits(integer = 10, fraction = 2)
    private BigDecimal pricePer30min;

    private List<String> facilities;

    private String description;
}
