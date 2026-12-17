package mini_project_group6.office_space_reservation.domain.member;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MemberTest {

    private Member member;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        member = new Member("testuser", "password");
        now = LocalDateTime.of(2026, 12, 16, 10, 0);
    }

    // 노쇼 횟수 누적
    @Test
    void recordNoShow() {
        member.recordNoShow(now);

        assertEquals(1, member.getNoShowCount());
        assertNull(member.getSuspendedUntil());
    }

    // 노쇼 2회까지 이용 정지 없음
    @Test
    void noSuspensionBeforeThreeNoShows() {
        member.recordNoShow(now);
        member.recordNoShow(now.plusDays(1));

        assertEquals(2, member.getNoShowCount());
        assertNull(member.getSuspendedUntil());
    }

    // 노쇼 3회 누적 시 7일 이용 정지
    @Test
    void suspendAfterThreeNoShows() {
        recordThreeNoShows();

        assertEquals(3, member.getNoShowCount());
        assertEquals(now.plusHours(168), member.getSuspendedUntil());
        assertEquals(now.plusHours(168).plusHours(720), member.getNoShowResetAt());
    }

    // 정지 기간 종료 직후에는 횟수 유지
    @Test
    void keepCountAfterSuspension() {
        recordThreeNoShows();

        member.resetNoShowIfNeeded(now.plusDays(7));

        assertEquals(3, member.getNoShowCount());
    }

    // 초기화 시각 이전에는 횟수 유지
    @Test
    void cannotResetBeforeDeadline() {
        recordThreeNoShows();

        member.resetNoShowIfNeeded(member.getNoShowResetAt().minusSeconds(1));

        assertEquals(3, member.getNoShowCount());
    }

    // 정지 종료 1개월 후 초기화
    @Test
    void resetAfter720Hours() {
        recordThreeNoShows();

        member.resetNoShowIfNeeded(now.plusHours(168).plusHours(720));

        assertEquals(0, member.getNoShowCount());
        assertNull(member.getSuspendedUntil());
        assertNull(member.getNoShowResetAt());
    }

    // 초기화 전 추가 노쇼 시 정지 기간 재설정
    @Test
    void suspendAgainBeforeReset() {
        recordThreeNoShows();

        LocalDateTime nextNoShow = now.plusDays(10);
        member.recordNoShow(nextNoShow);

        assertEquals(4, member.getNoShowCount());
        assertEquals(nextNoShow.plusHours(168), member.getSuspendedUntil());
        assertEquals(nextNoShow.plusHours(168).plusHours(720), member.getNoShowResetAt());
    }

    // 정지 기간 중 추가 노쇼 발생 시 기존 정지 종료일에서 168시간 연장
    @Test
    void extendSuspensionDuringSuspension() {
        recordThreeNoShows();

        LocalDateTime originalSuspendedUntil = member.getSuspendedUntil();

        LocalDateTime nextNoShow = now.plusDays(3);
        member.recordNoShow(nextNoShow);

        assertEquals(originalSuspendedUntil.plusHours(168), member.getSuspendedUntil());
        assertEquals(
                originalSuspendedUntil.plusHours(168).plusHours(720), member.getNoShowResetAt());
    }

    // 초기화 시각 이후 노쇼 발생 시 새로 누적
    @Test
    void recordNoShowAfterReset() {
        recordThreeNoShows();

        member.recordNoShow(member.getNoShowResetAt().plusDays(1));

        assertEquals(1, member.getNoShowCount());
        assertNull(member.getSuspendedUntil());
        assertNull(member.getNoShowResetAt());
    }

    // 초기 크레딧은 0
    @Test
    void initialCreditBalanceIsZero() {
        assertEquals(0L, member.getCreditBalance());
    }

    // 크레딧 정상 차감
    @Test
    void deductCreditSuccess() {
        // 테스트용으로 잔액을 먼저 설정
        member.restoreCredit(10000L);

        member.deductCredit(3000L);

        assertEquals(7000L, member.getCreditBalance());
    }

    // 잔액 부족 시 차감 불가
    @Test
    void cannotDeductInsufficientCredit() {
        assertThrows(IllegalStateException.class, () -> member.deductCredit(1000L));

        assertEquals(0L, member.getCreditBalance());
    }

    // 0 이하의 크레딧 차감 불가
    @Test
    void cannotDeductInvalidCredit() {
        assertThrows(IllegalArgumentException.class, () -> member.deductCredit(0L));

        assertThrows(IllegalArgumentException.class, () -> member.deductCredit(-1000L));
    }

    // 크레딧 정상 복구
    @Test
    void restoreCreditSuccess() {
        member.restoreCredit(10000L);

        assertEquals(10000L, member.getCreditBalance());
    }

    // 0 이하의 크레딧 복구 불가
    @Test
    void cannotRestoreInvalidCredit() {
        assertThrows(IllegalArgumentException.class, () -> member.restoreCredit(0L));

        assertThrows(IllegalArgumentException.class, () -> member.restoreCredit(-1000L));

        assertEquals(0L, member.getCreditBalance());
    }

    // 크레딧 복구 시 정수 오버플로 방지
    @Test
    void cannotRestoreCreditBeyondLongMaxValue() {
        member.restoreCredit(Long.MAX_VALUE);

        assertThrows(ArithmeticException.class, () -> member.restoreCredit(1L));

        assertEquals(Long.MAX_VALUE, member.getCreditBalance());
    }

    // 테스트용 노쇼 3회 누적
    private void recordThreeNoShows() {
        for (int i = 0; i < 3; i++) {
            member.recordNoShow(now);
        }
    }
}
