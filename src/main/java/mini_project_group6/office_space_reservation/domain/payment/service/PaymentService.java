package mini_project_group6.office_space_reservation.domain.payment.service;

import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.credit.service.CreditService;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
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
    private final MemberRepository memberRepository;
    private final CreditService creditService;

    // 예약 결제
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentResponse payReservation(Long memberId, Long reservationId) {

        // 1. 회원 잠금 및 조회
        Member member =
                memberRepository
                        .findMemberForUpdate(memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."));

        // 2. 예약 잠금 및 본인 예약 확인
        Reservation reservation =
                reservationRepository
                        .findReservationForUpdate(reservationId, memberId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."));

        // 3. 결제 대기 상태 확인
        if (reservation.getStatus() != ReservationStatus.PENDING_PAYMENT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "결제할 수 없는 예약 상태입니다.");
        }

        // 4. 결제 금액 확인
        Long amount = reservation.getTotalAmount();

        if (amount == null || amount <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "결제 금액이 올바르지 않습니다.");
        }

        // 5. 기존 성공 결제 확인
        if (paymentRepository.existsByReservation_IdAndStatus(reservationId, PaymentStatus.PAID)) {

            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 결제가 완료된 예약입니다.");
        }

        LocalDateTime now = LocalDateTime.now();

        // 6. 예약 조건, 회원 등급 및 요금 재검증 후 예약 확정
        reservationService.confirmPaidReservation(reservation, memberId, now);

        // 7. 크레딧 차감 및 거래 원장 저장
        creditService.deductReservationCredit(member, reservation, amount);

        // 8. 결제 정보 생성
        Payment payment = new Payment(reservation, amount);

        // 9. 크레딧 결제 완료 처리
        payment.pay(now);

        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        // 10. 결제 결과 반환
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

    // 본인 예약의 결제 내역 조회
    @Transactional(readOnly = true)
    public List<PaymentResponse> getPayments(Long memberId, Long reservationId) {

        // 본인 예약인지 확인
        reservationService.getReservation(memberId, reservationId);

        // 해당 예약의 결제 내역 조회
        return paymentRepository.findAllByReservation_Id(reservationId).stream()
                .map(payment ->
                        new PaymentResponse(
                                payment.getId(),
                                reservationId,
                                payment.getAmount(),
                                payment.getStatus(),
                                payment.getPaidAt(),
                                payment.getRefundedAmount(),
                                payment.getRefundedAt(),
                                payment.getCreatedAt(),
                                payment.getUpdatedAt()))
                .toList();
    }
}
