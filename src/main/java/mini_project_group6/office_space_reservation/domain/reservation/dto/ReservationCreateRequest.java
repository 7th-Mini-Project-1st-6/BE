package mini_project_group6.office_space_reservation.domain.reservation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class ReservationCreateRequest {

    @NotNull(message = "예약할 공간을 선택해 주세요.")
    @Positive(message = "공간 ID는 1 이상이어야 합니다.")
    private Long roomId;

    @Size(max = 200, message = "예약 제목은 200자 이하여야 합니다.")
    private String title;

    @NotNull(message = "이용 인원을 입력해 주세요.")
    @Positive(message = "이용 인원은 1명 이상이어야 합니다.")
    private Integer attendeeCount = 1;

    @NotNull(message = "시작 시각을 입력해 주세요.")
    @Future(message = "시작 시각은 현재 이후여야 합니다.")
    private LocalDateTime startAt;

    @NotNull(message = "종료 시각을 입력해 주세요.")
    @Future(message = "종료 시각은 현재 이후여야 합니다.")
    private LocalDateTime endAt;

    // 대여 장비 목록
    @Valid
    private List<@NotNull(message = "대여할 장비 정보를 입력해 주세요.") ReservationEquipmentRequest> equipments =
            List.of();
}
