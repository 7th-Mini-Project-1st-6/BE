package mini_project_group6.office_space_reservation.domain.payment.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import mini_project_group6.office_space_reservation.domain.payment.entity.PaymentStatus;

@Getter
@AllArgsConstructor
public class PaymentResponse {

    private Long id;
    private Long reservationId;
    private BigDecimal amount;
    private PaymentStatus status;
    private LocalDateTime paidAt;
    private BigDecimal refundedAmount;
    private LocalDateTime refundedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
