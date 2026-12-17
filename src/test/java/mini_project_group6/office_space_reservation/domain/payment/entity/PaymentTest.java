package mini_project_group6.office_space_reservation.domain.payment.entity;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import org.junit.jupiter.api.Test;

class PaymentTest {

    private Payment newPendingPayment() {
        return new Payment(mock(Reservation.class), new BigDecimal("10000"));
    }

    // 결제 생성
    @Test
    void createPayment() {

        Payment payment = newPendingPayment();

        assertEquals(PaymentStatus.PENDING, payment.getStatus());
        assertEquals(new BigDecimal("10000"), payment.getAmount());
        assertEquals(BigDecimal.ZERO, payment.getRefundedAmount());
        assertNull(payment.getPaidAt());
        assertNull(payment.getRefundedAt());
    }

    // 예약 정보가 없는 경우
    @Test
    void createPaymentWithoutReservation() {

        assertThrows(
                IllegalArgumentException.class, () -> new Payment(null, new BigDecimal("10000")));
    }

    // 잘못된 결제 금액
    @Test
    void createPaymentWithInvalidAmount() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new Payment(mock(Reservation.class), BigDecimal.ZERO));

        assertThrows(
                IllegalArgumentException.class,
                () -> new Payment(mock(Reservation.class), new BigDecimal("-1000")));

        assertThrows(
                IllegalArgumentException.class, () -> new Payment(mock(Reservation.class), null));
    }

    // 결제 성공
    @Test
    void paySuccess() {

        Payment payment = newPendingPayment();
        LocalDateTime now = LocalDateTime.now();

        payment.pay(now);

        assertEquals(PaymentStatus.PAID, payment.getStatus());
        assertEquals(now, payment.getPaidAt());
    }

    // 결제 실패
    @Test
    void failPayment() {

        Payment payment = newPendingPayment();

        payment.fail();

        assertEquals(PaymentStatus.FAILED, payment.getStatus());
        assertNull(payment.getPaidAt());
    }

    // 환불 요청
    @Test
    void requestRefund() {

        Payment payment = newPendingPayment();
        payment.pay(LocalDateTime.now());

        payment.requestRefund();

        assertEquals(PaymentStatus.REFUND_PENDING, payment.getStatus());
    }

    // 환불 완료
    @Test
    void refundSuccess() {

        Payment payment = newPendingPayment();

        LocalDateTime now = LocalDateTime.now();

        payment.pay(now);
        payment.requestRefund();
        payment.refund(now);

        assertEquals(PaymentStatus.REFUNDED, payment.getStatus());
        assertEquals(new BigDecimal("10000"), payment.getRefundedAmount());
        assertEquals(now, payment.getRefundedAt());
    }

    // 중복 결제 방지
    @Test
    void cannotPayTwice() {

        Payment payment = newPendingPayment();

        payment.pay(LocalDateTime.now());

        assertThrows(IllegalStateException.class, () -> payment.pay(LocalDateTime.now()));
    }

    // 결제 전 환불 요청 방지
    @Test
    void cannotRefundBeforePayment() {

        Payment payment = newPendingPayment();

        assertThrows(IllegalStateException.class, payment::requestRefund);
    }

    // 환불 요청 없이 환불 완료 불가
    @Test
    void cannotRefundWithoutRequest() {

        Payment payment = newPendingPayment();

        payment.pay(LocalDateTime.now());

        assertThrows(IllegalStateException.class, () -> payment.refund(LocalDateTime.now()));
    }
}
