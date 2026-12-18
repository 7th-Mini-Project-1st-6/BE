package mini_project_group6.office_space_reservation.domain.credit.dto;

import java.time.LocalDateTime;
import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransaction;
import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransactionType;

// 크레딧 거래 내역 응답 DTO
public record CreditTransactionResponse(
        Long id,
        Long reservationId,
        CreditTransactionType transactionType,
        Long amount,
        Long balanceBefore,
        Long balanceAfter,
        LocalDateTime createdAt) {

    // 거래 원장 Entity를 응답 DTO로 변환
    public static CreditTransactionResponse from(CreditTransaction transaction) {

        return new CreditTransactionResponse(
                transaction.getId(),
                transaction.getReservation() == null ? null : transaction.getReservation().getId(),
                transaction.getTransactionType(),
                transaction.getAmount(),
                transaction.getBalanceBefore(),
                transaction.getBalanceAfter(),
                transaction.getCreatedAt());
    }
}
