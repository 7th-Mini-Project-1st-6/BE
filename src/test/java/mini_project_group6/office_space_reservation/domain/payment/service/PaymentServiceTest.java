package mini_project_group6.office_space_reservation.domain.payment.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.LocalDateTime;
import java.util.List;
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
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock private PaymentRepository paymentRepository;

    @Mock private ReservationRepository reservationRepository;

    @Mock private ReservationService reservationService;

    @Mock private MemberRepository memberRepository;

    @Mock private Member member;

    @Mock private CreditTransactionRepository creditTransactionRepository;

    private CreditService creditService;

    private PaymentService paymentService;

    // 실제 크레딧 서비스 및 결제 서비스 초기화
    @BeforeEach
    void setUp() {

        creditService = spy(new CreditService(memberRepository, creditTransactionRepository));

        paymentService =
                new PaymentService(
                        paymentRepository,
                        reservationRepository,
                        reservationService,
                        memberRepository,
                        creditService);

        lenient().when(memberRepository.findMemberForUpdate(10L)).thenReturn(Optional.of(member));
    }

    // 예약 생성
    private Reservation createReservation(ReservationStatus status) {

        Reservation reservation = mock(Reservation.class);

        when(reservation.getStatus()).thenReturn(status);

        when(reservationRepository.findReservationForUpdate(1L, 10L))
                .thenReturn(Optional.of(reservation));

        return reservation;
    }

    // 정상 결제
    @Test
    void payReservationSuccess() {

        Reservation reservation = createReservation(ReservationStatus.PENDING_PAYMENT);

        when(reservation.getId()).thenReturn(1L);
        when(reservation.getTotalAmount()).thenReturn(10000L);
        when(member.getCreditBalance()).thenReturn(10000L, 0L);

        when(paymentRepository.existsByReservation_IdAndStatus(1L, PaymentStatus.PAID))
                .thenReturn(false);

        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = paymentService.payReservation(10L, 1L);

        assertEquals(PaymentStatus.PAID, response.getStatus());
        assertEquals(10000L, response.getAmount());
        assertNotNull(response.getPaidAt());

        verify(reservationService).confirmPaidReservation(eq(reservation), eq(10L), any());

        verify(paymentRepository).saveAndFlush(any(Payment.class));

        verify(member).deductCredit(10000L);

        verify(creditTransactionRepository).save(any());
    }

    // 이미 결제된 예약
    @Test
    void duplicatePayment() {

        Reservation reservation = createReservation(ReservationStatus.PENDING_PAYMENT);

        when(reservation.getTotalAmount()).thenReturn(10000L);

        when(paymentRepository.existsByReservation_IdAndStatus(1L, PaymentStatus.PAID))
                .thenReturn(true);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentService.payReservation(10L, 1L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(paymentRepository, never()).saveAndFlush(any());
        verify(reservationService, never()).confirmPaidReservation(any(), any(), any());
        verify(member, never()).deductCredit(anyLong());
    }

    // 결제 대기 상태가 아닌 예약
    @Test
    void cannotPayConfirmedReservation() {

        createReservation(ReservationStatus.CONFIRMED);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentService.payReservation(10L, 1L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(paymentRepository, never()).saveAndFlush(any());
        verify(member, never()).deductCredit(anyLong());
    }

    // 다른 회원의 예약 결제 방지
    @Test
    void cannotPayOtherMembersReservation() {

        when(reservationRepository.findReservationForUpdate(1L, 10L)).thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentService.payReservation(10L, 1L));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());

        verify(paymentRepository, never()).saveAndFlush(any());
        verify(member, never()).deductCredit(anyLong());
    }

    // 결제 금액이 0원인 경우
    @Test
    void invalidPaymentAmount() {

        Reservation reservation = createReservation(ReservationStatus.PENDING_PAYMENT);

        when(reservation.getTotalAmount()).thenReturn(0L);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentService.payReservation(10L, 1L));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verify(paymentRepository, never()).saveAndFlush(any());
        verify(member, never()).deductCredit(anyLong());
    }

    // 크레딧 잔액 부족 시 결제 실패
    @Test
    void insufficientCredit() {

        Reservation reservation = createReservation(ReservationStatus.PENDING_PAYMENT);

        when(reservation.getTotalAmount()).thenReturn(10000L);

        when(paymentRepository.existsByReservation_IdAndStatus(1L, PaymentStatus.PAID))
                .thenReturn(false);

        doThrow(new IllegalStateException("보유 크레딧이 부족합니다.")).when(member).deductCredit(10000L);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentService.payReservation(10L, 1L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals("보유 크레딧이 부족합니다.", exception.getReason());
        verify(reservationService).confirmPaidReservation(eq(reservation), eq(10L), any());
        verify(paymentRepository, never()).saveAndFlush(any());
    }

    // 보유 크레딧 전액 결제
    @Test
    void payWithExactCreditBalance() {

        Member realMember = mock(Member.class, CALLS_REAL_METHODS);
        realMember.restoreCredit(10000L);

        when(memberRepository.findMemberForUpdate(10L)).thenReturn(Optional.of(realMember));

        Reservation reservation = createReservation(ReservationStatus.PENDING_PAYMENT);

        when(reservation.getId()).thenReturn(1L);
        when(reservation.getTotalAmount()).thenReturn(10000L);

        when(paymentRepository.existsByReservation_IdAndStatus(1L, PaymentStatus.PAID))
                .thenReturn(false);

        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = paymentService.payReservation(10L, 1L);

        assertEquals(PaymentStatus.PAID, response.getStatus());
        assertEquals(10000L, response.getAmount());
        assertEquals(0L, realMember.getCreditBalance());
    }

    // 존재하지 않는 회원의 결제 방지
    @Test
    void cannotPayWithoutMember() {

        when(memberRepository.findMemberForUpdate(10L)).thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentService.payReservation(10L, 1L));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());

        verifyNoInteractions(reservationRepository);
        verifyNoInteractions(paymentRepository);
        verifyNoInteractions(reservationService);
    }

    // 정상 결제 내역 조회
    @Test
    void getPaymentsSuccess() {

        Reservation reservation = mock(Reservation.class);

        Payment payment = new Payment(reservation, 10000L);
        payment.pay(LocalDateTime.now());

        when(paymentRepository.findAllByReservation_Id(1L)).thenReturn(List.of(payment));

        var response = paymentService.getPayments(10L, 1L);

        assertEquals(1, response.size());
        assertEquals(10000L, response.get(0).getAmount());
        assertEquals(PaymentStatus.PAID, response.get(0).getStatus());
        assertEquals(0L, response.get(0).getRefundedAmount());

        verify(reservationService).getReservation(10L, 1L);
    }

    // 환불된 결제 내역 조회
    @Test
    void getRefundedPayments() {

        Reservation reservation = mock(Reservation.class);

        Payment payment = new Payment(reservation, 10000L);
        payment.pay(LocalDateTime.now().minusHours(1));
        payment.requestRefund();
        payment.refund(LocalDateTime.now());

        when(paymentRepository.findAllByReservation_Id(1L)).thenReturn(List.of(payment));

        var response = paymentService.getPayments(10L, 1L);

        assertEquals(1, response.size());
        assertEquals(PaymentStatus.REFUNDED, response.get(0).getStatus());
        assertEquals(10000L, response.get(0).getRefundedAmount());
        assertNotNull(response.get(0).getRefundedAt());

        verify(reservationService).getReservation(10L, 1L);
    }

    // 결제 내역이 없는 예약 조회
    @Test
    void getEmptyPayments() {

        when(paymentRepository.findAllByReservation_Id(1L)).thenReturn(List.of());

        var response = paymentService.getPayments(10L, 1L);

        assertTrue(response.isEmpty());

        verify(reservationService).getReservation(10L, 1L);
    }

    // 다른 회원의 결제 내역 조회 방지
    @Test
    void cannotGetOtherMembersPayments() {

        when(reservationService.getReservation(10L, 1L))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class, () -> paymentService.getPayments(10L, 1L));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());

        verifyNoInteractions(paymentRepository);
    }

    // 예약 확정 시점의 검증이 완료된 후 크레딧 차감 및 원장 저장
    @Test
    void validatesReservationBeforeDeductingCredit() {

        Reservation reservation = createReservation(ReservationStatus.PENDING_PAYMENT);

        when(reservation.getId()).thenReturn(1L);
        when(reservation.getTotalAmount()).thenReturn(10000L);

        when(member.getCreditBalance()).thenReturn(10000L, 0L);

        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        paymentService.payReservation(10L, 1L);

        var order =
                inOrder(
                        reservationService,
                        creditService,
                        creditTransactionRepository,
                        paymentRepository);

        order.verify(reservationService).confirmPaidReservation(eq(reservation), eq(10L), any());

        order.verify(creditService).deductReservationCredit(member, reservation, 10000L);

        order.verify(creditTransactionRepository).save(any());

        order.verify(paymentRepository).saveAndFlush(any(Payment.class));

        verify(member).deductCredit(10000L);
    }

    // 확정 시점 요금이 변경된 경우 크레딧 차감 없이 결제 실패
    @Test
    void doesNotDeductCreditWhenPriceChanges() {

        Reservation reservation = createReservation(ReservationStatus.PENDING_PAYMENT);

        when(reservation.getTotalAmount()).thenReturn(10000L);

        doThrow(
                        new ResponseStatusException(
                                HttpStatus.CONFLICT, "예약 요금이 변경되었습니다. 취소한 뒤 다시 예약해 주세요."))
                .when(reservationService)
                .confirmPaidReservation(eq(reservation), eq(10L), any());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentService.payReservation(10L, 1L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(member, never()).deductCredit(anyLong());
        verify(paymentRepository, never()).saveAndFlush(any());
    }
}
