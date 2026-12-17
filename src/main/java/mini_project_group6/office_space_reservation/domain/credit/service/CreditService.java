package mini_project_group6.office_space_reservation.domain.credit.service;

import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.credit.dto.CreditBalanceResponse;
import mini_project_group6.office_space_reservation.domain.credit.dto.CreditTransactionPageResponse;
import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransaction;
import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransactionType;
import mini_project_group6.office_space_reservation.domain.credit.repository.CreditTransactionRepository;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.member.MemberStatus;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class CreditService {

    private final MemberRepository memberRepository;
    private final CreditTransactionRepository creditTransactionRepository;

    // 크레딧 충전 및 거래 내역 저장
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CreditBalanceResponse chargeCredit(Long memberId, Long amount) {

        Member member = findMemberForUpdate(memberId);

        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "활성화된 회원만 크레딧을 충전할 수 있습니다.");
        }

        if (amount == null || amount <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "충전 금액은 0보다 커야 합니다.");
        }

        long balanceBefore = member.getCreditBalance();

        try {
            member.chargeCredit(amount);

        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage(), e);
        }

        saveTransaction(member, null, CreditTransactionType.CHARGE, amount, balanceBefore);

        return CreditBalanceResponse.from(member);
    }

    // 본인 크레딧 잔액 조회
    @Transactional(readOnly = true)
    public CreditBalanceResponse getBalance(Long memberId) {

        Member member = findMember(memberId);

        return CreditBalanceResponse.from(member);
    }

    // 본인 크레딧 거래 내역 페이징 조회
    @Transactional(readOnly = true)
    public CreditTransactionPageResponse getTransactions(Long memberId, int page, int size) {

        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "페이지는 0 이상, 크기는 1~100이어야 합니다.");
        }

        findMember(memberId);

        var transactions =
                creditTransactionRepository.findAllByMember_MemberIdOrderByCreatedAtDescIdDesc(
                        memberId, PageRequest.of(page, size));

        return CreditTransactionPageResponse.from(transactions);
    }

    // 예약 결제 크레딧 차감 및 거래 내역 저장
    @Transactional(propagation = Propagation.MANDATORY)
    public void deductReservationCredit(Member member, Reservation reservation, long amount) {

        validateDuplicateTransaction(
                reservation.getId(), CreditTransactionType.RESERVATION_PAYMENT);

        deductCredit(member, reservation, CreditTransactionType.RESERVATION_PAYMENT, amount);
    }

    // 예약 취소 크레딧 반환 및 거래 내역 저장
    @Transactional(propagation = Propagation.MANDATORY)
    public void refundReservationCredit(Member member, Reservation reservation, long amount) {

        validateDuplicateTransaction(reservation.getId(), CreditTransactionType.RESERVATION_REFUND);

        long balanceBefore = member.getCreditBalance();

        member.restoreCredit(amount);

        saveTransaction(
                member,
                reservation,
                CreditTransactionType.RESERVATION_REFUND,
                amount,
                balanceBefore);
    }

    // Pro 이용권 구매 크레딧 차감 및 거래 내역 저장
    @Transactional(propagation = Propagation.MANDATORY)
    public void deductProSubscriptionCredit(Member member, long amount) {

        deductCredit(member, null, CreditTransactionType.PRO_SUBSCRIPTION, amount);
    }

    // 크레딧 차감 및 거래 원장 기록 공통 처리
    private void deductCredit(
            Member member,
            Reservation reservation,
            CreditTransactionType transactionType,
            long amount) {

        long balanceBefore = member.getCreditBalance();

        try {
            member.deductCredit(amount);

        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage(), e);
        }

        saveTransaction(member, reservation, transactionType, amount, balanceBefore);
    }

    // 동일 예약의 중복 결제 및 반환 거래 검증
    private void validateDuplicateTransaction(
            Long reservationId, CreditTransactionType transactionType) {

        if (creditTransactionRepository.existsByReservation_IdAndTransactionType(
                reservationId, transactionType)) {

            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 처리된 크레딧 거래입니다.");
        }
    }

    // 크레딧 거래 원장 저장
    private void saveTransaction(
            Member member,
            Reservation reservation,
            CreditTransactionType transactionType,
            long amount,
            long balanceBefore) {

        CreditTransaction transaction =
                new CreditTransaction(
                        member,
                        reservation,
                        transactionType,
                        amount,
                        balanceBefore,
                        member.getCreditBalance());

        creditTransactionRepository.save(transaction);
    }

    // 회원 잠금 및 조회
    private Member findMemberForUpdate(Long memberId) {

        return memberRepository
                .findMemberForUpdate(memberId)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."));
    }

    // 회원 정보 조회
    private Member findMember(Long memberId) {

        return memberRepository
                .findById(memberId)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."));
    }
}
