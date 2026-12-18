package mini_project_group6.office_space_reservation.domain.credit.dto;

import mini_project_group6.office_space_reservation.domain.member.Member;

// 크레딧 잔액 및 충전 가능 금액 응답 DTO
public record CreditBalanceResponse(
        Long creditBalance, Long maxChargeBalance, Long chargeableAmount) {

    // 회원 정보를 크레딧 잔액 응답으로 변환
    public static CreditBalanceResponse from(Member member) {

        long balance = member.getCreditBalance();

        return new CreditBalanceResponse(
                balance,
                Member.MAX_CHARGE_BALANCE,
                Math.max(0L, Member.MAX_CHARGE_BALANCE - balance));
    }
}
