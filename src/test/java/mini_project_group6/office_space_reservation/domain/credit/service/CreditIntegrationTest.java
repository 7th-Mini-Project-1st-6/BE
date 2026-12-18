package mini_project_group6.office_space_reservation.domain.credit.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransactionType;
import mini_project_group6.office_space_reservation.domain.credit.repository.CreditTransactionRepository;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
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
class CreditIntegrationTest {

    @Autowired private CreditService creditService;

    @Autowired private MemberRepository memberRepository;

    @Autowired private CreditTransactionRepository creditTransactionRepository;

    @Autowired private TransactionTemplate transactionTemplate;

    private Long memberId;

    // 테스트 회원 생성
    @BeforeEach
    void setUp() {

        Member member =
                memberRepository.saveAndFlush(
                        new Member("credit-" + UUID.randomUUID(), "test-password"));

        memberId = member.getMemberId();
    }

    // 실제 DB에 저장된 크레딧 잔액 조회
    private long getCreditBalance() {

        return memberRepository.findById(memberId).orElseThrow().getCreditBalance();
    }

    // 충전 요청 실행 및 충돌 오류 처리
    private boolean executeCharge(long amount) {

        try {
            creditService.chargeCredit(memberId, amount);
            return true;

        } catch (ResponseStatusException e) {

            if (e.getStatusCode() == HttpStatus.CONFLICT) {
                return false;
            }

            throw e;
        }
    }

    // 크레딧 충전 및 거래 원장 DB 저장 검증
    @Test
    void chargeCreditSuccess() {

        creditService.chargeCredit(memberId, 50000L);

        assertEquals(50000L, getCreditBalance());

        var response = creditService.getTransactions(memberId, 0, 10);

        assertEquals(1L, response.totalElements());

        var transaction = response.content().get(0);

        assertEquals(CreditTransactionType.CHARGE, transaction.transactionType());

        assertEquals(50000L, transaction.amount());
        assertEquals(0L, transaction.balanceBefore());
        assertEquals(50000L, transaction.balanceAfter());
        assertNotNull(transaction.createdAt());
    }

    // 최대 충전 한도까지 충전 허용
    @Test
    void chargeExactlyAtLimit() {

        creditService.chargeCredit(memberId, 90000L);
        creditService.chargeCredit(memberId, 10000L);

        assertEquals(100000L, getCreditBalance());

        var response = creditService.getTransactions(memberId, 0, 10);

        assertEquals(2L, response.totalElements());
        assertEquals(100000L, response.content().get(0).balanceAfter());
    }

    // 충전 한도 초과 시 잔액 및 거래 원장 유지
    @Test
    void rejectsChargeOverLimit() {

        creditService.chargeCredit(memberId, 90000L);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> creditService.chargeCredit(memberId, 10001L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals(90000L, getCreditBalance());

        var response = creditService.getTransactions(memberId, 0, 10);

        assertEquals(1L, response.totalElements());
    }

    // 충전 실패 시 잔액과 거래 원장 전체 롤백
    @Test
    void rollsBackCreditAndTransaction() {

        assertThrows(
                IllegalStateException.class,
                () ->
                        transactionTemplate.executeWithoutResult(status -> {
                            creditService.chargeCredit(memberId, 50000L);

                            throw new IllegalStateException("롤백 테스트");
                        }));

        assertEquals(0L, getCreditBalance());

        var response = creditService.getTransactions(memberId, 0, 10);

        assertEquals(0L, response.totalElements());
    }

    // 동시 충전 요청 시 최대 보유 한도 초과 방지
    @Test
    void preventsConcurrentChargeOverLimit() throws Exception {

        creditService.chargeCredit(memberId, 90000L);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {

            Future<Boolean> first =
                    executor.submit(() -> {
                        ready.countDown();
                        start.await();

                        return executeCharge(10000L);
                    });

            Future<Boolean> second =
                    executor.submit(() -> {
                        ready.countDown();
                        start.await();

                        return executeCharge(10000L);
                    });

            assertTrue(ready.await(5, TimeUnit.SECONDS));

            start.countDown();

            int successCount =
                    (first.get(30, TimeUnit.SECONDS) ? 1 : 0)
                            + (second.get(30, TimeUnit.SECONDS) ? 1 : 0);

            assertEquals(1, successCount);
            assertEquals(100000L, getCreditBalance());

            var response = creditService.getTransactions(memberId, 0, 10);

            assertEquals(2L, response.totalElements());

        } finally {

            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(30, TimeUnit.SECONDS);
        }
    }

    // 거래 내역 최신순 조회 및 페이징 검증
    @Test
    void getTransactionsWithPagination() {

        for (int i = 0; i < 5; i++) {
            creditService.chargeCredit(memberId, 1000L);
        }

        var firstPage = creditService.getTransactions(memberId, 0, 2);

        var lastPage = creditService.getTransactions(memberId, 2, 2);

        assertEquals(5L, firstPage.totalElements());
        assertEquals(3, firstPage.totalPages());
        assertEquals(2, firstPage.content().size());

        assertTrue(firstPage.first());
        assertFalse(firstPage.last());

        assertEquals(5000L, firstPage.content().get(0).balanceAfter());
        assertEquals(4000L, firstPage.content().get(1).balanceAfter());

        assertEquals(1, lastPage.content().size());
        assertTrue(lastPage.last());
    }

    // 테스트에서 생성한 거래 원장 및 회원 삭제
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
