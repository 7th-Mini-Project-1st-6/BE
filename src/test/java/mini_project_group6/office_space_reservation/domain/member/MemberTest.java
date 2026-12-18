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

    // 정상적인 크레딧 충전 검증
    @Test
    void chargeCreditSuccess() {

        Member member = new Member("test-user", "password");

        member.chargeCredit(50000L);

        assertEquals(50000L, member.getCreditBalance());
    }

    // 최대 충전 한도까지 충전 허용
    @Test
    void chargeCreditExactlyAtLimit() {

        Member member = new Member("test-user", "password");

        member.chargeCredit(90000L);
        member.chargeCredit(10000L);

        assertEquals(100000L, member.getCreditBalance());
    }

    // 충전 후 최대 보유 한도 초과 방지
    @Test
    void cannotChargeCreditOverLimit() {

        Member member = new Member("test-user", "password");

        member.chargeCredit(90000L);

        assertThrows(IllegalStateException.class, () -> member.chargeCredit(10001L));

        assertEquals(90000L, member.getCreditBalance());
    }

    // 0 이하의 크레딧 충전 방지
    @Test
    void cannotChargeInvalidAmount() {

        Member member = new Member("test-user", "password");

        assertThrows(IllegalArgumentException.class, () -> member.chargeCredit(0L));

        assertThrows(IllegalArgumentException.class, () -> member.chargeCredit(-1000L));

        assertEquals(0L, member.getCreditBalance());
    }

    // 예약 반환으로 최대 충전 한도를 초과하는 것은 허용
    @Test
    void refundCanExceedChargeLimit() {

        Member member = new Member("test-user", "password");

        member.chargeCredit(100000L);
        member.restoreCredit(5000L);

        assertEquals(105000L, member.getCreditBalance());
    }

    // 반환으로 충전 한도를 초과한 회원의 추가 충전 방지
    @Test
    void cannotChargeWhenBalanceExceedsLimit() {

        Member member = new Member("test-user", "password");

        member.chargeCredit(100000L);
        member.restoreCredit(5000L);

        assertThrows(IllegalStateException.class, () -> member.chargeCredit(1L));

        assertEquals(105000L, member.getCreditBalance());

        // 잔액이 한도 미만으로 내려가면 다시 충전 가능
        member.deductCredit(10000L);
        member.chargeCredit(5000L);

        assertEquals(100000L, member.getCreditBalance());
    }

    // Pro 활성화 시 전환일 포함 30일 이용 기간 설정
    @Test
    void activateProSuccess() {

        Member member = new Member("pro-user", "password");

        LocalDateTime now = LocalDateTime.of(2026, 12, 18, 15, 30);

        member.activatePro(now);

        assertEquals(MemberGrade.PRO, member.getGrade());
        assertEquals(now, member.getProStartedAt());

        assertEquals(LocalDateTime.of(2027, 1, 17, 0, 0), member.getProExpiresAt());

        assertTrue(member.isProActive(now));
    }

    // 가입 시각과 관계없이 만료 시각은 동일한 날짜의 자정
    @Test
    void proExpirationDoesNotDependOnActivationHour() {

        Member first = new Member("first-user", "password");
        Member second = new Member("second-user", "password");

        first.activatePro(LocalDateTime.of(2026, 12, 18, 0, 1));

        second.activatePro(LocalDateTime.of(2026, 12, 18, 23, 59));

        assertEquals(first.getProExpiresAt(), second.getProExpiresAt());
    }

    // Pro 만료 직전까지 이용 가능
    @Test
    void proIsActiveBeforeExpiration() {

        Member member = new Member("pro-user", "password");

        member.activatePro(LocalDateTime.of(2026, 12, 18, 10, 0));

        LocalDateTime beforeExpiration = member.getProExpiresAt().minusSeconds(1);

        assertTrue(member.isProActive(beforeExpiration));

        assertEquals(MemberGrade.PRO, member.getEffectiveGrade(beforeExpiration));

        assertFalse(member.expireProIfNeeded(beforeExpiration));
    }

    // 정확한 만료 시각부터 Basic 등급 적용
    @Test
    void proExpiresExactlyAtMidnight() {

        Member member = new Member("pro-user", "password");

        member.activatePro(LocalDateTime.of(2026, 12, 18, 10, 0));

        LocalDateTime expiresAt = member.getProExpiresAt();

        assertFalse(member.isProActive(expiresAt));

        assertEquals(MemberGrade.BASIC, member.getEffectiveGrade(expiresAt));

        // 스케줄러 실행 전에는 저장 등급이 PRO일 수 있음
        assertEquals(MemberGrade.PRO, member.getGrade());

        assertTrue(member.expireProIfNeeded(expiresAt));

        assertEquals(MemberGrade.BASIC, member.getGrade());
    }

    // Pro 이용 기간 중 중복 활성화 방지
    @Test
    void cannotActivateProWhileActive() {

        Member member = new Member("pro-user", "password");

        LocalDateTime now = LocalDateTime.of(2026, 12, 18, 10, 0);

        member.activatePro(now);

        LocalDateTime originalExpiration = member.getProExpiresAt();

        assertThrows(IllegalStateException.class, () -> member.activatePro(now.plusDays(1)));

        assertEquals(originalExpiration, member.getProExpiresAt());
    }

    // Pro 만료 이후 신규 이용 기간 생성 가능
    @Test
    void canActivateProAgainAfterExpiration() {

        Member member = new Member("pro-user", "password");

        member.activatePro(LocalDateTime.of(2026, 12, 18, 10, 0));

        member.expireProIfNeeded(member.getProExpiresAt());

        LocalDateTime reactivationTime = LocalDateTime.of(2027, 1, 20, 14, 0);

        member.activatePro(reactivationTime);

        assertEquals(MemberGrade.PRO, member.getGrade());

        assertEquals(reactivationTime, member.getProStartedAt());

        assertEquals(LocalDateTime.of(2027, 2, 19, 0, 0), member.getProExpiresAt());
    }

    // 반복 만료 처리 시 회원 상태 및 크레딧 유지
    @Test
    void proExpirationDoesNotDeductCredit() {

        Member member = new Member("pro-user", "password");

        member.chargeCredit(100000L);

        member.activatePro(LocalDateTime.of(2026, 12, 18, 10, 0));

        LocalDateTime expiresAt = member.getProExpiresAt();

        assertTrue(member.expireProIfNeeded(expiresAt));

        assertFalse(member.expireProIfNeeded(expiresAt.plusDays(1)));

        assertEquals(MemberGrade.BASIC, member.getGrade());
        assertEquals(100000L, member.getCreditBalance());
    }
}
