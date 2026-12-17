package mini_project_group6.office_space_reservation.domain.payment.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.payment.entity.Payment;
import mini_project_group6.office_space_reservation.domain.payment.entity.PaymentStatus;
import mini_project_group6.office_space_reservation.domain.payment.repository.PaymentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock private PaymentRepository paymentRepository;

    @Mock private ReservationRepository reservationRepository;

    @Mock private ReservationService reservationService;

    @InjectMocks private PaymentService paymentService;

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
        when(reservation.getTotalAmount()).thenReturn(new BigDecimal("10000"));

        when(paymentRepository.existsByReservation_IdAndStatus(1L, PaymentStatus.PAID))
                .thenReturn(false);

        when(paymentRepository.saveAndFlush(any(Payment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = paymentService.payReservation(10L, 1L);

        assertEquals(PaymentStatus.PAID, response.getStatus());
        assertEquals(new BigDecimal("10000"), response.getAmount());
        assertNotNull(response.getPaidAt());

        verify(reservationService).confirmPaidReservation(eq(reservation), eq(10L), any());

        verify(paymentRepository).saveAndFlush(any(Payment.class));
    }

    // 이미 결제된 예약
    @Test
    void duplicatePayment() {

        Reservation reservation = createReservation(ReservationStatus.PENDING_PAYMENT);

        when(reservation.getTotalAmount()).thenReturn(new BigDecimal("10000"));

        when(paymentRepository.existsByReservation_IdAndStatus(1L, PaymentStatus.PAID))
                .thenReturn(true);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentService.payReservation(10L, 1L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(paymentRepository, never()).saveAndFlush(any());
        verify(reservationService, never()).confirmPaidReservation(any(), any(), any());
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
    }

    // 결제 금액이 0원인 경우
    @Test
    void invalidPaymentAmount() {

        Reservation reservation = createReservation(ReservationStatus.PENDING_PAYMENT);

        when(reservation.getTotalAmount()).thenReturn(BigDecimal.ZERO);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentService.payReservation(10L, 1L));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verify(paymentRepository, never()).saveAndFlush(any());
    }
}
