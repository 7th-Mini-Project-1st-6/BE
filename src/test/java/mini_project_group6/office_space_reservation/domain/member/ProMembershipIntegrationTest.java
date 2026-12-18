package mini_project_group6.office_space_reservation.domain.member;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransactionType;
import mini_project_group6.office_space_reservation.domain.credit.repository.CreditTransactionRepository;
import mini_project_group6.office_space_reservation.domain.credit.service.CreditService;
import mini_project_group6.office_space_reservation.domain.member.scheduler.ProMembershipScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Tag("integration")
@SpringBootTest
@ActiveProfiles("test")
@Isolated
class ProMembershipIntegrationTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @Autowired private MemberService memberService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private CreditService creditService;
    @Autowired private CreditTransactionRepository creditTransactionRepository;
    @Autowired private ProMembershipScheduler proMembershipScheduler;
    @Autowired private TransactionTemplate transactionTemplate;

    private Long memberId;

    // 테스트 회원 생성
    @BeforeEach
    void setUp() {

        Member member =
                memberRepository.saveAndFlush(
                        new Member("pro-" + UUID.randomUUID(), "test-password"));

        memberId = member.getMemberId();
    }

    // 실제 DB 회원 정보 조회
    private Member getMember() {

        return memberRepository.findById(memberId).orElseThrow();
    }

    // Pro 구매 거래 원장 개수 조회
    private long getProTransactionCount() {

        return creditService.getTransactions(memberId, 0, 100).content().stream()
                .filter(transaction ->
                        transaction.transactionType() == CreditTransactionType.PRO_SUBSCRIPTION)
                .count();
    }

    // 만료된 Pro 이용 기간 구성
    private void prepareExpiredPro() {

        Member member = getMember();

        member.activatePro(LocalDateTime.now(KST).minusDays(31));

        memberRepository.saveAndFlush(member);
    }

    // 동시 Pro 가입 요청 및 중복 구매 오류 처리
    private boolean executeUpgrade() {

        try {
            memberService.changeMyGrade(memberId, MemberGrade.PRO);

            return true;

        } catch (ResponseStatusException e) {

            if (e.getStatusCode() == HttpStatus.CONFLICT) {
                return false;
            }

            throw e;
        }
    }

    // Pro 구매 및 실제 크레딧 차감과 거래 원장 저장
    @Test
    void purchaseProSuccess() {

        creditService.chargeCredit(memberId, 100000L);

        memberService.changeMyGrade(memberId, MemberGrade.PRO);

        Member saved = getMember();

        assertEquals(MemberGrade.PRO, saved.getGrade());
        assertEquals(1000L, saved.getCreditBalance());

        assertTrue(saved.isProActive(LocalDateTime.now(KST)));

        assertEquals(
                saved.getProStartedAt().toLocalDate().plusDays(30).atStartOfDay(),
                saved.getProExpiresAt());

        var response = creditService.getTransactions(memberId, 0, 10);

        assertEquals(2L, response.totalElements());

        var transaction = response.content().get(0);

        assertEquals(CreditTransactionType.PRO_SUBSCRIPTION, transaction.transactionType());

        assertEquals(99000L, transaction.amount());
        assertEquals(100000L, transaction.balanceBefore());
        assertEquals(1000L, transaction.balanceAfter());
        assertNull(transaction.reservationId());
    }

    // 잔액 부족 시 Pro 전환 및 거래 원장 저장 방지
    @Test
    void rejectsProPurchaseWithInsufficientCredit() {

        creditService.chargeCredit(memberId, 98999L);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> memberService.changeMyGrade(memberId, MemberGrade.PRO));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        Member saved = getMember();

        assertEquals(MemberGrade.BASIC, saved.getGrade());
        assertEquals(98999L, saved.getCreditBalance());
        assertNull(saved.getProStartedAt());
        assertNull(saved.getProExpiresAt());
        assertEquals(0L, getProTransactionCount());
    }

    // Pro 이용권 구매 실패 시 잔액과 이용 기간 전체 롤백
    @Test
    void rollsBackProPurchase() {

        creditService.chargeCredit(memberId, 100000L);

        assertThrows(
                IllegalStateException.class,
                () ->
                        transactionTemplate.executeWithoutResult(status -> {
                            memberService.changeMyGrade(memberId, MemberGrade.PRO);

                            throw new IllegalStateException("롤백 테스트");
                        }));

        Member saved = getMember();

        assertEquals(MemberGrade.BASIC, saved.getGrade());
        assertEquals(100000L, saved.getCreditBalance());
        assertNull(saved.getProStartedAt());
        assertNull(saved.getProExpiresAt());
        assertEquals(0L, getProTransactionCount());
    }

    // 중도 해지 요청에도 기존 Pro 이용 기간 유지
    @Test
    void keepsProUntilExpiration() {

        creditService.chargeCredit(memberId, 100000L);

        memberService.changeMyGrade(memberId, MemberGrade.PRO);

        LocalDateTime expiresAt = getMember().getProExpiresAt();

        memberService.changeMyGrade(memberId, MemberGrade.BASIC);

        Member saved = getMember();

        assertEquals(MemberGrade.PRO, saved.getGrade());
        assertEquals(expiresAt, saved.getProExpiresAt());
        assertEquals(1000L, saved.getCreditBalance());
        assertEquals(1L, getProTransactionCount());
    }

    // 동일 회원의 동시 Pro 가입 및 중복 차감 방지
    @Test
    void preventsConcurrentProPurchase() throws Exception {

        // 두 번 구매할 수 있는 잔액을 구성하여 중복 가입 자체를 검증
        Member member = getMember();
        member.restoreCredit(198000L);
        memberRepository.saveAndFlush(member);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {

            Future<Boolean> first =
                    executor.submit(() -> {
                        ready.countDown();
                        start.await();

                        return executeUpgrade();
                    });

            Future<Boolean> second =
                    executor.submit(() -> {
                        ready.countDown();
                        start.await();

                        return executeUpgrade();
                    });

            assertTrue(ready.await(5, TimeUnit.SECONDS));

            start.countDown();

            int successCount =
                    (first.get(30, TimeUnit.SECONDS) ? 1 : 0)
                            + (second.get(30, TimeUnit.SECONDS) ? 1 : 0);

            assertEquals(1, successCount);

            Member saved = getMember();

            assertEquals(MemberGrade.PRO, saved.getGrade());
            assertEquals(99000L, saved.getCreditBalance());
            assertEquals(1L, getProTransactionCount());

        } finally {

            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(30, TimeUnit.SECONDS);
        }
    }

    // 스케줄러를 통한 만료 회원의 Basic 자동 전환
    @Test
    void schedulerExpiresProMembership() {

        prepareExpiredPro();

        creditService.chargeCredit(memberId, 50000L);

        proMembershipScheduler.processProExpirations();

        Member saved = getMember();

        assertEquals(MemberGrade.BASIC, saved.getGrade());

        assertFalse(saved.isProActive(LocalDateTime.now(KST)));

        assertEquals(50000L, saved.getCreditBalance());

        // 만료 시 추가 차감 및 자동 갱신 없음
        assertEquals(0L, getProTransactionCount());
    }

    // 아직 만료되지 않은 Pro 회원의 등급 유지
    @Test
    void schedulerKeepsActiveProMembership() {

        creditService.chargeCredit(memberId, 100000L);

        memberService.changeMyGrade(memberId, MemberGrade.PRO);

        proMembershipScheduler.processProExpirations();

        Member saved = getMember();

        assertEquals(MemberGrade.PRO, saved.getGrade());
        assertEquals(1000L, saved.getCreditBalance());
        assertEquals(1L, getProTransactionCount());
    }

    // 회원 정보 조회 시 만료 상태를 DB에 반영
    @Test
    void getMyInfoExpiresProMembership() {

        prepareExpiredPro();

        Member response = memberService.getMyInfo(memberId);

        assertEquals(MemberGrade.BASIC, response.getGrade());
        assertEquals(MemberGrade.BASIC, getMember().getGrade());
        assertEquals(0L, getProTransactionCount());
    }

    // Pro 만료 후 재가입 및 신규 이용 기간 생성
    @Test
    void canPurchaseProAgainAfterExpiration() {

        creditService.chargeCredit(memberId, 100000L);

        memberService.changeMyGrade(memberId, MemberGrade.PRO);

        // 첫 번째 Pro 이용 기간이 만료된 상황 구성
        prepareExpiredPro();

        proMembershipScheduler.processProExpirations();

        assertEquals(MemberGrade.BASIC, getMember().getGrade());

        creditService.chargeCredit(memberId, 99000L);

        memberService.changeMyGrade(memberId, MemberGrade.PRO);

        Member saved = getMember();

        assertEquals(MemberGrade.PRO, saved.getGrade());
        assertEquals(1000L, saved.getCreditBalance());

        assertTrue(saved.isProActive(LocalDateTime.now(KST)));

        assertEquals(2L, getProTransactionCount());
    }

    // 거래 원장 및 테스트 회원 정리
    @AfterEach
    void cleanUp() {

        if (memberId != null) {

            transactionTemplate.executeWithoutResult(status -> {
                creditTransactionRepository.deleteAllByMember_MemberId(memberId);

                creditTransactionRepository.flush();

                memberRepository.deleteById(memberId);
                memberRepository.flush();
            });
        }
    }
}
