package mini_project_group6.office_space_reservation.domain.reservation.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.credit.repository.CreditTransactionRepository;
import mini_project_group6.office_space_reservation.domain.credit.service.CreditService;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.payment.entity.Payment;
import mini_project_group6.office_space_reservation.domain.payment.entity.PaymentStatus;
import mini_project_group6.office_space_reservation.domain.payment.repository.PaymentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationEquipmentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class ReservationRefundTest {

    private static final Long MEMBER_ID = 10L;
    private static final Long RESERVATION_ID = 1L;
    private static final long PAYMENT_AMOUNT = 3000L;
    private static final long CREDIT_BALANCE = 7000L;
    // 운영정책 기준 시간대
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @Mock private ReservationRepository reservationRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private ReservationEquipmentService reservationEquipmentService;
    @Mock private ReservationEquipmentRepository reservationEquipmentRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private CreditTransactionRepository creditTransactionRepository;

    private ReservationService reservationService;

    private Member member;

    // 실제 크레딧 서비스 및 예약 서비스 초기화
    @BeforeEach
    void setUp() {

        CreditService creditService =
                new CreditService(memberRepository, creditTransactionRepository);

        reservationService =
                new ReservationService(
                        reservationRepository,
                        roomRepository,
                        memberRepository,
                        reservationEquipmentService,
                        reservationEquipmentRepository,
                        paymentRepository,
                        creditService);

        member = mock(Member.class, CALLS_REAL_METHODS);
        member.restoreCredit(CREDIT_BALANCE);

        lenient()
                .when(memberRepository.findMemberForUpdate(MEMBER_ID))
                .thenReturn(Optional.of(member));
    }

    // 본인 예약 조회 설정
    private Reservation createReservation(ReservationStatus status) {

        Reservation reservation = mock(Reservation.class);

        when(reservation.getStatus()).thenReturn(status);

        when(reservationRepository.findReservationForUpdate(RESERVATION_ID, MEMBER_ID))
                .thenReturn(Optional.of(reservation));

        return reservation;
    }

    // 결제 완료 내역 생성
    private Payment createPaidPayment(Reservation reservation) {

        Payment payment = new Payment(reservation, PAYMENT_AMOUNT);

        payment.pay(LocalDateTime.now(KST).minusHours(1));

        when(paymentRepository.findByReservation_IdAndStatus(RESERVATION_ID, PaymentStatus.PAID))
                .thenReturn(Optional.of(payment));

        return payment;
    }

    // 24시간 이상 남은 유료 예약 취소 시 전액 환불
    @Test
    void refundCreditSuccess() {

        Reservation reservation = createReservation(ReservationStatus.CONFIRMED);

        when(reservation.getTotalAmount()).thenReturn(PAYMENT_AMOUNT);
        when(reservation.getEarliestStartAt()).thenReturn(LocalDateTime.now(KST).plusHours(25));
        Payment payment = createPaidPayment(reservation);

        reservationService.cancelReservation(MEMBER_ID, RESERVATION_ID);

        assertEquals(10000L, member.getCreditBalance());
        assertEquals(PaymentStatus.REFUNDED, payment.getStatus());
        assertEquals(PAYMENT_AMOUNT, payment.getRefundedAmount());
        assertNotNull(payment.getRefundedAt());

        verify(reservation).cancel(any(LocalDateTime.class));

        verify(creditTransactionRepository).save(any());
    }

    // 24시간 미만 남은 유료 예약 취소 시 환불 없음
    @Test
    void noRefundWithin24Hours() {

        Reservation reservation = createReservation(ReservationStatus.CONFIRMED);

        when(reservation.getTotalAmount()).thenReturn(PAYMENT_AMOUNT);
        when(reservation.getEarliestStartAt()).thenReturn(LocalDateTime.now(KST).plusHours(23));

        Payment payment = createPaidPayment(reservation);

        reservationService.cancelReservation(MEMBER_ID, RESERVATION_ID);

        assertEquals(CREDIT_BALANCE, member.getCreditBalance());
        assertEquals(PaymentStatus.PAID, payment.getStatus());
        assertEquals(0L, payment.getRefundedAmount());
        assertNull(payment.getRefundedAt());

        verify(reservation).cancel(any(LocalDateTime.class));
        verify(creditTransactionRepository, never()).save(any());
    }

    // 결제 대기 예약 취소 시 크레딧 변동 없음
    @Test
    void cancelPendingPaymentReservation() {

        Reservation reservation = createReservation(ReservationStatus.PENDING_PAYMENT);

        reservationService.cancelReservation(MEMBER_ID, RESERVATION_ID);

        assertEquals(CREDIT_BALANCE, member.getCreditBalance());

        verify(reservation).cancel(any(LocalDateTime.class));
        verifyNoInteractions(paymentRepository);
    }

    // 무료 예약 취소 시 크레딧 변동 없음
    @Test
    void cancelFreeReservation() {

        Reservation reservation = createReservation(ReservationStatus.CONFIRMED);

        when(reservation.getTotalAmount()).thenReturn(0L);

        reservationService.cancelReservation(MEMBER_ID, RESERVATION_ID);

        assertEquals(CREDIT_BALANCE, member.getCreditBalance());

        verify(reservation).cancel(any(LocalDateTime.class));
        verifyNoInteractions(paymentRepository);
    }

    // 이미 취소된 예약의 재취소 및 중복 환불 방지
    @Test
    void cannotRefundCancelledReservation() {

        Reservation reservation = createReservation(ReservationStatus.CANCELLED);

        doThrow(new IllegalStateException("이미 취소된 예약입니다."))
                .when(reservation)
                .cancel(any(LocalDateTime.class));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> reservationService.cancelReservation(MEMBER_ID, RESERVATION_ID));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals(CREDIT_BALANCE, member.getCreditBalance());

        verifyNoInteractions(paymentRepository);
    }

    // 예약 시작 이후 취소 방지
    @Test
    void cannotCancelAfterStart() {

        Reservation reservation = createReservation(ReservationStatus.CONFIRMED);

        doThrow(new IllegalStateException("이미 시작된 예약입니다."))
                .when(reservation)
                .cancel(any(LocalDateTime.class));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> reservationService.cancelReservation(MEMBER_ID, RESERVATION_ID));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals(CREDIT_BALANCE, member.getCreditBalance());

        verifyNoInteractions(paymentRepository);
    }

    // 노쇼 예약의 취소 및 환불 방지
    @Test
    void cannotRefundNoShowReservation() {

        Reservation reservation = createReservation(ReservationStatus.NO_SHOW);

        doThrow(new IllegalStateException("취소할 수 없는 예약입니다."))
                .when(reservation)
                .cancel(any(LocalDateTime.class));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> reservationService.cancelReservation(MEMBER_ID, RESERVATION_ID));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals(CREDIT_BALANCE, member.getCreditBalance());

        verifyNoInteractions(paymentRepository);
    }

    // 다른 회원의 예약 취소 방지
    @Test
    void cannotCancelOtherMembersReservation() {

        when(reservationRepository.findReservationForUpdate(RESERVATION_ID, MEMBER_ID))
                .thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> reservationService.cancelReservation(MEMBER_ID, RESERVATION_ID));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        assertEquals(CREDIT_BALANCE, member.getCreditBalance());

        verifyNoInteractions(paymentRepository);
    }

    // 예약 시작 정확히 24시간 전 취소
    @Test
    void refundEligibleExactly24HoursBefore() {

        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 10, 0);
        LocalDateTime startAt = now.plusHours(24);

        assertTrue(ReservationService.isRefundEligible(startAt, now));
    }

    // 예약 시작 24시간 1초 전 취소
    @Test
    void refundEligibleMoreThan24HoursBefore() {

        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 10, 0);
        LocalDateTime startAt = now.plusHours(24).plusSeconds(1);

        assertTrue(ReservationService.isRefundEligible(startAt, now));
    }

    // 예약 시작 23시간 59분 59초 전 취소
    @Test
    void refundNotEligibleLessThan24HoursBefore() {

        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 10, 0);
        LocalDateTime startAt = now.plusHours(24).minusSeconds(1);

        assertFalse(ReservationService.isRefundEligible(startAt, now));
    }

    // 예약을 뒤로 미뤄도 기존 반환 마감 시각이 지나면 환불 불가
    @Test
    void postponedReservationCannotExtendRefundDeadline() {

        Reservation reservation = createReservation(ReservationStatus.CONFIRMED);

        LocalDateTime now = LocalDateTime.now(KST);

        when(reservation.getTotalAmount()).thenReturn(PAYMENT_AMOUNT);

        lenient().when(reservation.getStartAt()).thenReturn(now.plusHours(72));

        when(reservation.getEarliestStartAt()).thenReturn(now.plusHours(23));

        Payment payment = createPaidPayment(reservation);

        reservationService.cancelReservation(MEMBER_ID, RESERVATION_ID);

        assertEquals(CREDIT_BALANCE, member.getCreditBalance());
        assertEquals(PaymentStatus.PAID, payment.getStatus());
        assertEquals(0L, payment.getRefundedAmount());

        verify(reservation).cancel(any(LocalDateTime.class));

        verify(creditTransactionRepository, never()).save(any());
    }

    // 예약을 변경해도 반환 마감 시각 이전이면 전액 환불
    @Test
    void changedReservationCanBeRefundedBeforeDeadline() {

        Reservation reservation = createReservation(ReservationStatus.CONFIRMED);

        LocalDateTime now = LocalDateTime.now(KST);

        when(reservation.getTotalAmount()).thenReturn(PAYMENT_AMOUNT);

        lenient().when(reservation.getStartAt()).thenReturn(now.plusHours(72));

        when(reservation.getEarliestStartAt()).thenReturn(now.plusHours(25));

        Payment payment = createPaidPayment(reservation);

        reservationService.cancelReservation(MEMBER_ID, RESERVATION_ID);

        assertEquals(CREDIT_BALANCE + PAYMENT_AMOUNT, member.getCreditBalance());

        assertEquals(PaymentStatus.REFUNDED, payment.getStatus());
        assertEquals(PAYMENT_AMOUNT, payment.getRefundedAmount());

        verify(creditTransactionRepository).save(any());
    }
}
