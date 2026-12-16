package mini_project_group6.office_space_reservation.domain.equipment.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 수정할 값만 보낸다. 보내지 않은 값은 기존 값을 유지한다.
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class EquipmentUpdateRequest {

    @Size(max = 100)
    @Pattern(regexp = "(?s).*\\S.*") // 공백만 입력할 수 없다. null은 가능
    private String name;

    @PositiveOrZero
    @Digits(integer = 10, fraction = 2)
    private BigDecimal pricePer30min;

    @PositiveOrZero private Integer totalQuantity;
}
