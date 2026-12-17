package mini_project_group6.office_space_reservation.domain.reservation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public record ReservationUpdateRequest(
        @Positive Long roomId,
        @Size(max = 200) String title,
        @Positive Integer attendeeCount,
        @Future LocalDateTime startAt,
        @Future LocalDateTime endAt,
        @Valid List<@NotNull ReservationEquipmentRequest> equipments) {}
