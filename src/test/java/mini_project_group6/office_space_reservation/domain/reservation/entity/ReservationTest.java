package mini_project_group6.office_space_reservation.domain.reservation.entity;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReservationTest {

    private Reservation reservation;
    private LocalDateTime startAt;
    private LocalDateTime endAt;

    @BeforeEach
    void setUp() {
        startAt = LocalDateTime.of(2026, 12, 20, 10, 0);
        endAt = startAt.plusHours(1);

        reservation =
                new Reservation(
                        null,
                        null,
                        "테스트 예약",
                        1,
                        startAt,
                        endAt,
                        MemberGrade.BASIC,
                        BigDecimal.valueOf(5000));

        reservation.confirm(startAt.minusDays(1));
    }

    // 체크인 제한 시간에는 노쇼 처리 불가
    @Test
    void noShowAtDeadline() {
        assertFalse(reservation.markNoShow(startAt.plusMinutes(15)));
        assertEquals(ReservationStatus.CONFIRMED, reservation.getStatus());
    }

    // 체크인 제한 시간 초과 시 노쇼 처리
    @Test
    void noShowAfterDeadline() {
        assertTrue(reservation.markNoShow(startAt.plusMinutes(15).plusSeconds(1)));
        assertEquals(ReservationStatus.NO_SHOW, reservation.getStatus());
    }

    // 중복 노쇼 처리 방지
    @Test
    void duplicateNoShow() {
        LocalDateTime now = startAt.plusMinutes(16);

        assertTrue(reservation.markNoShow(now));
        assertFalse(reservation.markNoShow(now));
    }

    // 체크인한 예약은 노쇼 처리 불가
    @Test
    void checkedInCannotBeNoShow() {
        reservation.checkIn(startAt);

        assertFalse(reservation.markNoShow(startAt.plusMinutes(16)));
        assertEquals(ReservationStatus.CHECKED_IN, reservation.getStatus());
    }

    // 이용 종료 전에는 완료 처리 불가
    @Test
    void cannotCompleteBeforeEnd() {
        reservation.checkIn(startAt);

        assertFalse(reservation.complete(endAt.minusSeconds(1)));
        assertEquals(ReservationStatus.CHECKED_IN, reservation.getStatus());
    }

    // 이용 종료 시 완료 처리
    @Test
    void completeAtEnd() {
        reservation.checkIn(startAt);

        assertTrue(reservation.complete(endAt));
        assertEquals(ReservationStatus.COMPLETED, reservation.getStatus());
    }

    // 미체크인 예약은 완료 처리 불가
    @Test
    void unCheckedInCannotComplete() {
        assertFalse(reservation.complete(endAt));
    }
}
