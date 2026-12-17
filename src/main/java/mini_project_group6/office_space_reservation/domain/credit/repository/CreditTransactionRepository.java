package mini_project_group6.office_space_reservation.domain.credit.repository;

import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransaction;
import mini_project_group6.office_space_reservation.domain.credit.entity.CreditTransactionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

public interface CreditTransactionRepository extends JpaRepository<CreditTransaction, Long> {

    // 본인 크레딧 거래 내역을 최신순으로 조회
    Page<CreditTransaction> findAllByMember_MemberIdOrderByCreatedAtDescIdDesc(
            Long memberId, Pageable pageable);

    // 동일 예약의 결제 및 반환 거래 중복 여부 확인
    boolean existsByReservation_IdAndTransactionType(
            Long reservationId, CreditTransactionType transactionType);

    // 특정 회원의 크레딧 거래 내역 삭제
    @Transactional
    void deleteAllByMember_MemberId(Long memberId);

    // 특정 예약과 관련된 크레딧 거래 내역 삭제
    @Transactional
    void deleteAllByReservation_Id(Long reservationId);
}
