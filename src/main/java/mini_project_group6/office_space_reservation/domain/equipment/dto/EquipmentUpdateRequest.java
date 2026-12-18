package mini_project_group6.office_space_reservation.domain.equipment.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 수정할 값만 보낸다. 보내지 않은 값은 기존 값을 유지한다.
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class EquipmentUpdateRequest {

    @Size(max = 100, message = "장비 이름은 100자 이하여야 합니다.")
    // 공백만 입력할 수 없다. null은 가능
    @Pattern(regexp = "(?s).*\\S.*", message = "장비 이름은 공백만 입력할 수 없습니다.")
    private String name;

    @PositiveOrZero(message = "30분당 이용 요금은 0원 이상이어야 합니다.")
    @Digits(integer = 10, fraction = 2, message = "30분당 이용 요금은 10자리 이하여야 합니다.")
    private Long pricePer30min;

    @PositiveOrZero(message = "보유 수량은 0개 이상이어야 합니다.")
    private Integer totalQuantity;
}
