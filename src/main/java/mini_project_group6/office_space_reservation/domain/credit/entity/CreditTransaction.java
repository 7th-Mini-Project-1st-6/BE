package mini_project_group6.office_space_reservation.domain.credit.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(
        name = "credit_transaction",
        indexes = {
            @Index(name = "idx_credit_transaction_member", columnList = "member_id, created_at")
        },
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uq_credit_transaction_reservation_type",
                    columnNames = {"reservation_id", "transaction_type"})
        })
@Check(name = "ck_credit_transaction_amount", constraints = "amount > 0")
@Check(
        name = "ck_credit_transaction_balance",
        constraints = "balance_before >= 0 AND balance_after >= 0")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CreditTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 거래 회원
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "member_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_credit_transaction_member"))
    private Member member;

    // 관련 예약 (충전 및 Pro 구매 시 NULL)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "reservation_id",
            foreignKey = @ForeignKey(name = "fk_credit_transaction_reservation"))
    private Reservation reservation;

    // 거래 유형
    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, length = 30)
    private CreditTransactionType transactionType;

    // 거래 금액
    @Column(nullable = false)
    private Long amount;

    // 거래 이전 잔액
    @Column(name = "balance_before", nullable = false)
    private Long balanceBefore;

    // 거래 이후 잔액
    @Column(name = "balance_after", nullable = false)
    private Long balanceAfter;

    // 거래 생성 시각
    @CreationTimestamp
    @Column(
            name = "created_at",
            nullable = false,
            updatable = false,
            columnDefinition = "DATETIME(3)")
    private LocalDateTime createdAt;

    // 크레딧 거래 내역 생성 및 잔액 변동 검증
    public CreditTransaction(
            Member member,
            Reservation reservation,
            CreditTransactionType transactionType,
            Long amount,
            Long balanceBefore,
            Long balanceAfter) {

        if (member == null || transactionType == null) {
            throw new IllegalArgumentException("회원 및 거래 유형이 필요합니다.");
        }

        if (amount == null || amount <= 0) {
            throw new IllegalArgumentException("거래 금액은 0보다 커야 합니다.");
        }

        if (balanceBefore == null
                || balanceAfter == null
                || balanceBefore < 0
                || balanceAfter < 0) {

            throw new IllegalArgumentException("크레딧 잔액은 음수일 수 없습니다.");
        }

        boolean reservationRelated =
                transactionType == CreditTransactionType.RESERVATION_PAYMENT
                        || transactionType == CreditTransactionType.RESERVATION_REFUND;

        if (reservationRelated != (reservation != null)) {
            throw new IllegalArgumentException("거래 유형과 예약 정보가 일치하지 않습니다.");
        }

        long expectedBalance =
                switch (transactionType) {
                    case CHARGE, RESERVATION_REFUND -> Math.addExact(balanceBefore, amount);

                    case RESERVATION_PAYMENT, PRO_SUBSCRIPTION ->
                            Math.subtractExact(balanceBefore, amount);
                };

        if (expectedBalance != balanceAfter) {
            throw new IllegalArgumentException("거래 금액과 잔액 변동이 일치하지 않습니다.");
        }

        this.member = member;
        this.reservation = reservation;
        this.transactionType = transactionType;
        this.amount = amount;
        this.balanceBefore = balanceBefore;
        this.balanceAfter = balanceAfter;
    }
}
