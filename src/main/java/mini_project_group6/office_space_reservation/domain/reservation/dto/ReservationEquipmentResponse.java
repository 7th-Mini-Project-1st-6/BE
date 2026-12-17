package mini_project_group6.office_space_reservation.domain.reservation.dto;

public record ReservationEquipmentResponse(
        Long equipmentId, String equipmentName, Integer quantity, Long unitPricePer30min) {}
