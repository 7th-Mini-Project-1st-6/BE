package mini_project_group6.office_space_reservation.domain.reservation.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class ReservationCreateRequest {

    @NotNull @Positive private Long roomId;

    @Size(max = 200)
    private String title;

    @NotNull @Positive private Integer attendeeCount = 1;

    @NotNull @Future private LocalDateTime startAt;

    @NotNull @Future private LocalDateTime endAt;
}
