package mini_project_group6.office_space_reservation.domain.reservation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public record ReservationUpdateRequest(
        @Positive(message = "공간 ID는 1 이상이어야 합니다.") Long roomId,
        @Size(max = 200, message = "예약 제목은 200자 이하여야 합니다.") String title,
        @Positive(message = "이용 인원은 1명 이상이어야 합니다.") Integer attendeeCount,
        @Future(message = "시작 시각은 현재 이후여야 합니다.") LocalDateTime startAt,
        @Future(message = "종료 시각은 현재 이후여야 합니다.") LocalDateTime endAt,
        @Valid
                List<@NotNull(message = "대여할 장비 정보를 입력해 주세요.") ReservationEquipmentRequest>
                        equipments) {}
