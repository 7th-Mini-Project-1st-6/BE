package mini_project_group6.office_space_reservation.domain.reservation.entity;

import static org.junit.jupiter.api.Assertions.*;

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
                new Reservation(null, null, "테스트 예약", 1, startAt, endAt, MemberGrade.BASIC, 5000L);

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

    // 최초 예약의 시작 시각이 반환 기준으로 저장되는지 확인
    @Test
    void earliestStartAtIsInitialized() {
        assertEquals(startAt, reservation.getEarliestStartAt());
    }

    // 기존 예약 시작까지 24시간 미만이면 변경 불가
    @Test
    void cannotUpdateWithin24HoursOfOriginalStart() {
        LocalDateTime now = startAt.minusHours(24).plusSeconds(1);
        LocalDateTime newStartAt = startAt.plusDays(2);

        assertThrows(IllegalStateException.class, () -> updateSchedule(newStartAt, now));

        assertEquals(startAt, reservation.getStartAt());
    }

    // 변경 후 예약 시작까지 24시간 미만이면 변경 불가
    @Test
    void cannotUpdateToStartWithin24Hours() {
        LocalDateTime now = startAt.minusDays(2);
        LocalDateTime newStartAt = now.plusHours(24).minusSeconds(1);

        assertThrows(IllegalStateException.class, () -> updateSchedule(newStartAt, now));

        assertEquals(startAt, reservation.getStartAt());
    }

    // 정확히 24시간 남은 기존 예약은 변경 가능
    @Test
    void canUpdateExactly24HoursBeforeOriginalStart() {
        LocalDateTime now = startAt.minusHours(24);
        LocalDateTime newStartAt = startAt.plusDays(1);

        updateSchedule(newStartAt, now);

        assertEquals(newStartAt, reservation.getStartAt());
    }

    // 변경 후 예약 시작까지 정확히 24시간 남으면 변경 가능
    @Test
    void canUpdateToStartExactly24HoursLater() {
        LocalDateTime now = startAt.minusDays(2);
        LocalDateTime newStartAt = now.plusHours(24);

        updateSchedule(newStartAt, now);

        assertEquals(newStartAt, reservation.getStartAt());
        assertEquals(newStartAt, reservation.getEarliestStartAt());
    }

    // 예약을 뒤로 미뤄도 최초 시작 시각 유지
    @Test
    void postponingReservationKeepsEarliestStartAt() {
        LocalDateTime now = startAt.minusDays(2);
        LocalDateTime newStartAt = startAt.plusDays(1);

        updateSchedule(newStartAt, now);

        assertEquals(newStartAt, reservation.getStartAt());
        assertEquals(startAt, reservation.getEarliestStartAt());
    }

    // 여러 번 변경해도 가장 이른 시작 시각 유지
    @Test
    void multipleUpdatesKeepEarliestStartAt() {
        LocalDateTime now = startAt.minusDays(3);
        LocalDateTime earlierStartAt = startAt.minusDays(1);
        LocalDateTime laterStartAt = startAt.plusDays(2);

        updateSchedule(earlierStartAt, now);
        updateSchedule(laterStartAt, now);

        assertEquals(laterStartAt, reservation.getStartAt());
        assertEquals(earlierStartAt, reservation.getEarliestStartAt());
    }

    private void updateSchedule(LocalDateTime newStartAt, LocalDateTime now) {

        reservation.update(null, "변경된 예약", 1, newStartAt, newStartAt.plusHours(1), 5000L, now);
    }
}
