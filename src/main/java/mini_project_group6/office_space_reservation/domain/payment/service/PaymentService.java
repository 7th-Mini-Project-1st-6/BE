package mini_project_group6.office_space_reservation.domain.payment.service;

import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.payment.dto.PaymentResponse;
import mini_project_group6.office_space_reservation.domain.payment.entity.Payment;
import mini_project_group6.office_space_reservation.domain.payment.entity.PaymentStatus;
import mini_project_group6.office_space_reservation.domain.payment.repository.PaymentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final ReservationRepository reservationRepository;
    private final ReservationService reservationService;

    // 예약 결제
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentResponse payReservation(Long memberId, Long reservationId) {

        // 예약 잠금 및 본인 예약 확인
        Reservation reservation =
                reservationRepository
                        .findReservationForUpdate(reservationId, memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."));

        // 결제 대기 상태 확인
        if (reservation.getStatus() != ReservationStatus.PENDING_PAYMENT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "결제할 수 없는 예약 상태입니다.");
        }

        // 결제 금액 확인
        if (reservation.getTotalAmount() == null || reservation.getTotalAmount().signum() <= 0) {

            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "결제 금액이 올바르지 않습니다.");
        }

        // 기존 성공 결제 확인
        if (paymentRepository.existsByReservation_IdAndStatus(reservationId, PaymentStatus.PAID)) {

            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 결제가 완료된 예약입니다.");
        }

        LocalDateTime now = LocalDateTime.now();

        // 결제 전 예약 조건 재검증 및 예약 확정
        reservationService.confirmPaidReservation(reservation, memberId, now);

        // 결제 정보 생성
        Payment payment = new Payment(reservation, reservation.getTotalAmount());

        // PG 미연동 단계: 테스트용 결제 승인 성공 처리
        payment.pay(now);

        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        return new PaymentResponse(
                savedPayment.getId(),
                reservation.getId(),
                savedPayment.getAmount(),
                savedPayment.getStatus(),
                savedPayment.getPaidAt(),
                savedPayment.getRefundedAmount(),
                savedPayment.getRefundedAt(),
                savedPayment.getCreatedAt(),
                savedPayment.getUpdatedAt());
    }
}
