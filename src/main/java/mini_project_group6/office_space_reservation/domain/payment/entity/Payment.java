package mini_project_group6.office_space_reservation.domain.payment.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "payment",
        indexes = {@Index(name = "idx_payment_reservation", columnList = "reservation_id, status")})
@Check(name = "ck_payment_amount", constraints = "amount > 0")
@Check(name = "ck_payment_refund", constraints = "refunded_amount = 0 OR refunded_amount = amount")
@Check(
        name = "ck_payment_status",
        constraints = "status IN ('PENDING', 'PAID', 'FAILED', 'REFUND_PENDING', 'REFUNDED')")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 대상 예약
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "reservation_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_payment_reservation"))
    private Reservation reservation;

    // 결제 요청 금액
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    // 결제 상태
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    // 결제 완료 시각
    @Column(name = "paid_at", columnDefinition = "DATETIME(3)")
    private LocalDateTime paidAt;

    // 실제 환불 금액
    @Column(
            name = "refunded_amount",
            nullable = false,
            precision = 12,
            scale = 2,
            columnDefinition = "DECIMAL(12,2) DEFAULT 0")
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    // 환불 완료 시각
    @Column(name = "refunded_at", columnDefinition = "DATETIME(3)")
    private LocalDateTime refundedAt;

    @CreationTimestamp
    @Column(
            name = "created_at",
            nullable = false,
            updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(3)")
    private LocalDateTime updatedAt;

    public Payment(Reservation reservation, BigDecimal amount) {

        if (reservation == null) {
            throw new IllegalArgumentException("예약 정보가 필요합니다.");
        }

        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("결제 금액은 0보다 커야 합니다.");
        }

        this.reservation = reservation;
        this.amount = amount;
        this.status = PaymentStatus.PENDING;
    }

    // 결제 완료
    public void pay(LocalDateTime now) {

        if (this.status != PaymentStatus.PENDING) {
            throw new IllegalStateException("결제할 수 없는 상태입니다.");
        }

        this.status = PaymentStatus.PAID;
        this.paidAt = now;
    }

    // 결제 실패
    public void fail() {

        if (this.status != PaymentStatus.PENDING) {
            throw new IllegalStateException("결제 실패 처리할 수 없는 상태입니다.");
        }

        this.status = PaymentStatus.FAILED;
    }

    // 환불 요청
    public void requestRefund() {

        if (this.status != PaymentStatus.PAID) {
            throw new IllegalStateException("환불할 수 없는 상태입니다.");
        }

        this.status = PaymentStatus.REFUND_PENDING;
    }

    // 환불 완료
    public void refund(LocalDateTime now) {

        if (this.status != PaymentStatus.REFUND_PENDING) {
            throw new IllegalStateException("환불 대기 상태가 아닙니다.");
        }

        this.status = PaymentStatus.REFUNDED;
        this.refundedAmount = this.amount;
        this.refundedAt = now;
    }
}
