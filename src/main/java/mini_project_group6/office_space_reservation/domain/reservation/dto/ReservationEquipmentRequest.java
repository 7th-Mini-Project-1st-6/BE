package mini_project_group6.office_space_reservation.domain.reservation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ReservationEquipmentRequest(
        // 대여할 장비 ID
        @NotNull(message = "장비 ID를 입력해 주세요.") @Positive(message = "장비 ID는 1 이상이어야 합니다.")
                Long equipmentId,
        // 대여 수량
        @NotNull(message = "대여 수량을 입력해 주세요.") @Positive(message = "대여 수량은 1개 이상이어야 합니다.")
                Integer quantity) {}
