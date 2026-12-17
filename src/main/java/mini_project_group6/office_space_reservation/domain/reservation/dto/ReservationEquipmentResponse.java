package mini_project_group6.office_space_reservation.domain.reservation.dto;

import java.math.BigDecimal;

public record ReservationEquipmentResponse(
        Long equipmentId, String equipmentName, Integer quantity, BigDecimal unitPricePer30min) {}
