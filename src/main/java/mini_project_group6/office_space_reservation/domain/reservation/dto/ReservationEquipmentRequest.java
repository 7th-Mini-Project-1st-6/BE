package mini_project_group6.office_space_reservation.domain.reservation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ReservationEquipmentRequest(
        // 대여할 장비 ID
        @NotNull @Positive Long equipmentId,
        // 대여 수량
        @NotNull @Positive Integer quantity) {}
