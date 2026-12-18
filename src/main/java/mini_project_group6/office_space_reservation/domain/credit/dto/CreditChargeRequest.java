package mini_project_group6.office_space_reservation.domain.credit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

// 크레딧 충전 요청 DTO
public record CreditChargeRequest(
        @NotNull(message = "충전 금액을 입력해야 합니다.")
                @Positive(message = "충전 금액은 0보다 커야 합니다.")
                @Max(value = 100000, message = "충전 금액은 100,000을 초과할 수 없습니다.")
                Long amount) {}
