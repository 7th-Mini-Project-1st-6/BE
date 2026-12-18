package mini_project_group6.office_space_reservation.domain.room.dto;

import java.time.LocalDate;
import java.util.List;

public record RoomAvailabilityResponse(
        LocalDate date, List<Slot> slots, List<EquipmentAvailability> equipments) {

    public record Slot(String start, String end, boolean available) {}

    public record EquipmentAvailability(
            Long id, String name, Long pricePer30min, List<Integer> remaining) {}
}
