package mini_project_group6.office_space_reservation.domain.equipment.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class EquipmentCreateRequest {

    @NotBlank(message = "장비 이름을 입력해 주세요.")
    @Size(max = 100, message = "장비 이름은 100자 이하여야 합니다.")
    private String name;

    @NotNull(message = "30분당 이용 요금을 입력해 주세요.")
    @PositiveOrZero(message = "30분당 이용 요금은 0원 이상이어야 합니다.")
    @Digits(integer = 10, fraction = 2, message = "30분당 이용 요금은 10자리 이하여야 합니다.")
    private Long pricePer30min;

    @NotNull(message = "보유 수량을 입력해 주세요.")
    @PositiveOrZero(message = "보유 수량은 0개 이상이어야 합니다.")
    private Integer totalQuantity;
}
