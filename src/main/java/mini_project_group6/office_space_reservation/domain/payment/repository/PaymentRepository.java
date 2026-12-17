package mini_project_group6.office_space_reservation.domain.payment.repository;

import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.payment.entity.Payment;
import mini_project_group6.office_space_reservation.domain.payment.entity.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    // 예약별 결제 내역 조회
    List<Payment> findAllByReservation_Id(Long reservationId);

    // 예약의 결제 완료 내역 조회
    Optional<Payment> findByReservation_IdAndStatus(Long reservationId, PaymentStatus status);

    // 특정 예약의 특정 결제 상태 존재 여부
    boolean existsByReservation_IdAndStatus(Long reservationId, PaymentStatus status);
}
