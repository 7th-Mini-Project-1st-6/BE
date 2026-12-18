package mini_project_group6.office_space_reservation.domain.credit.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransaction;
import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransactionType;
import mini_project_group6.office_space_reservation.domain.credit.repository.CreditTransactionRepository;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CreditServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long RESERVATION_ID = 10L;

    @Mock private MemberRepository memberRepository;

    @Mock private CreditTransactionRepository creditTransactionRepository;

    @InjectMocks private CreditService creditService;

    private Member member;

    // 테스트 회원 및 초기 크레딧 설정
    @BeforeEach
    void setUp() {

        member = new Member("credit-user", "password");
        member.chargeCredit(30000L);
    }

    // 저장된 거래 원장의 유형 및 잔액 변동 검증
    private void verifyTransaction(
            CreditTransactionType type,
            long amount,
            long balanceBefore,
            long balanceAfter,
            Reservation reservation) {

        ArgumentCaptor<CreditTransaction> captor = ArgumentCaptor.forClass(CreditTransaction.class);

        verify(creditTransactionRepository).save(captor.capture());

        CreditTransaction transaction = captor.getValue();

        assertSame(member, transaction.getMember());
        assertEquals(type, transaction.getTransactionType());
        assertEquals(amount, transaction.getAmount());
        assertEquals(balanceBefore, transaction.getBalanceBefore());
        assertEquals(balanceAfter, transaction.getBalanceAfter());
        assertEquals(reservation, transaction.getReservation());
    }

    // 크레딧 충전 및 거래 원장 저장
    @Test
    void chargeCreditSuccess() {

        when(memberRepository.findMemberForUpdate(MEMBER_ID)).thenReturn(Optional.of(member));

        var response = creditService.chargeCredit(MEMBER_ID, 20000L);

        assertEquals(50000L, response.creditBalance());
        assertEquals(50000L, response.chargeableAmount());
        assertEquals(100000L, response.maxChargeBalance());

        verifyTransaction(CreditTransactionType.CHARGE, 20000L, 30000L, 50000L, null);
    }

    // 충전 한도 초과 시 거래 원장 저장 방지
    @Test
    void cannotChargeOverLimit() {

        when(memberRepository.findMemberForUpdate(MEMBER_ID)).thenReturn(Optional.of(member));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> creditService.chargeCredit(MEMBER_ID, 70001L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        assertEquals(30000L, member.getCreditBalance());

        verify(creditTransactionRepository, never()).save(any());
    }

    // 잘못된 충전 금액 거부
    @Test
    void cannotChargeInvalidAmount() {

        when(memberRepository.findMemberForUpdate(MEMBER_ID)).thenReturn(Optional.of(member));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> creditService.chargeCredit(MEMBER_ID, 0L));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        assertEquals(30000L, member.getCreditBalance());

        verifyNoInteractions(creditTransactionRepository);
    }

    // 존재하지 않는 회원의 충전 방지
    @Test
    void cannotChargeWithoutMember() {

        when(memberRepository.findMemberForUpdate(MEMBER_ID)).thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> creditService.chargeCredit(MEMBER_ID, 10000L));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());

        verifyNoInteractions(creditTransactionRepository);
    }

    // 본인 크레딧 잔액 및 충전 가능 금액 조회
    @Test
    void getBalanceSuccess() {

        when(memberRepository.findById(MEMBER_ID)).thenReturn(Optional.of(member));

        var response = creditService.getBalance(MEMBER_ID);

        assertEquals(30000L, response.creditBalance());
        assertEquals(70000L, response.chargeableAmount());
    }

    // 충전 한도 초과 상태에서 충전 가능 금액은 0
    @Test
    void chargeableAmountIsZeroWhenBalanceExceedsLimit() {

        member.restoreCredit(80000L);

        when(memberRepository.findById(MEMBER_ID)).thenReturn(Optional.of(member));

        var response = creditService.getBalance(MEMBER_ID);

        assertEquals(110000L, response.creditBalance());
        assertEquals(0L, response.chargeableAmount());
    }

    // 예약 결제 크레딧 차감 및 거래 원장 저장
    @Test
    void deductReservationCreditSuccess() {

        Reservation reservation = mock(Reservation.class);

        when(reservation.getId()).thenReturn(RESERVATION_ID);

        creditService.deductReservationCredit(member, reservation, 10000L);

        assertEquals(20000L, member.getCreditBalance());

        verifyTransaction(
                CreditTransactionType.RESERVATION_PAYMENT, 10000L, 30000L, 20000L, reservation);
    }

    // 잔액 부족 시 예약 결제 거래 저장 방지
    @Test
    void cannotDeductInsufficientCredit() {

        Reservation reservation = mock(Reservation.class);

        when(reservation.getId()).thenReturn(RESERVATION_ID);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> creditService.deductReservationCredit(member, reservation, 40000L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        assertEquals(30000L, member.getCreditBalance());

        verify(creditTransactionRepository, never()).save(any());
    }

    // 동일 예약의 중복 크레딧 차감 방지
    @Test
    void cannotDeductDuplicateReservationCredit() {

        Reservation reservation = mock(Reservation.class);

        when(reservation.getId()).thenReturn(RESERVATION_ID);

        when(creditTransactionRepository.existsByReservation_IdAndTransactionType(
                        RESERVATION_ID, CreditTransactionType.RESERVATION_PAYMENT))
                .thenReturn(true);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> creditService.deductReservationCredit(member, reservation, 10000L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        assertEquals(30000L, member.getCreditBalance());

        verify(creditTransactionRepository, never()).save(any());
    }

    // 충전 상한을 초과하는 예약 반환 및 거래 원장 저장
    @Test
    void refundReservationCreditSuccess() {

        member.chargeCredit(70000L);

        Reservation reservation = mock(Reservation.class);

        when(reservation.getId()).thenReturn(RESERVATION_ID);

        creditService.refundReservationCredit(member, reservation, 5000L);

        assertEquals(105000L, member.getCreditBalance());

        verifyTransaction(
                CreditTransactionType.RESERVATION_REFUND, 5000L, 100000L, 105000L, reservation);
    }

    // 동일 예약의 중복 크레딧 반환 방지
    @Test
    void cannotRefundDuplicateReservationCredit() {

        Reservation reservation = mock(Reservation.class);

        when(reservation.getId()).thenReturn(RESERVATION_ID);

        when(creditTransactionRepository.existsByReservation_IdAndTransactionType(
                        RESERVATION_ID, CreditTransactionType.RESERVATION_REFUND))
                .thenReturn(true);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> creditService.refundReservationCredit(member, reservation, 5000L));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        assertEquals(30000L, member.getCreditBalance());

        verify(creditTransactionRepository, never()).save(any());
    }

    // Pro 이용권 구매 크레딧 차감 및 거래 원장 저장
    @Test
    void deductProSubscriptionCreditSuccess() {

        member.chargeCredit(70000L);

        creditService.deductProSubscriptionCredit(member, 99000L);

        assertEquals(1000L, member.getCreditBalance());

        verifyTransaction(CreditTransactionType.PRO_SUBSCRIPTION, 99000L, 100000L, 1000L, null);
    }

    // 본인 거래 내역 페이징 조회
    @Test
    void getTransactionsSuccess() {

        CreditTransaction transaction =
                new CreditTransaction(
                        member, null, CreditTransactionType.CHARGE, 30000L, 0L, 30000L);

        PageRequest pageable = PageRequest.of(0, 10);

        when(memberRepository.findById(MEMBER_ID)).thenReturn(Optional.of(member));

        when(creditTransactionRepository.findAllByMember_MemberIdOrderByCreatedAtDescIdDesc(
                        MEMBER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(transaction), pageable, 1));

        var response = creditService.getTransactions(MEMBER_ID, 0, 10);

        assertEquals(1, response.content().size());
        assertEquals(1L, response.totalElements());
        assertEquals(1, response.totalPages());
        assertTrue(response.first());
        assertTrue(response.last());

        assertEquals(CreditTransactionType.CHARGE, response.content().get(0).transactionType());

        assertEquals(30000L, response.content().get(0).amount());
    }

    // 잘못된 페이징 요청 거부
    @Test
    void cannotGetTransactionsWithInvalidPage() {

        assertThrows(
                ResponseStatusException.class,
                () -> creditService.getTransactions(MEMBER_ID, -1, 10));

        assertThrows(
                ResponseStatusException.class,
                () -> creditService.getTransactions(MEMBER_ID, 0, 0));

        assertThrows(
                ResponseStatusException.class,
                () -> creditService.getTransactions(MEMBER_ID, 0, 101));

        verifyNoInteractions(memberRepository);
        verifyNoInteractions(creditTransactionRepository);
    }
}
