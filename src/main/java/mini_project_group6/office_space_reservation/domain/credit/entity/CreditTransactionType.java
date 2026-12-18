package mini_project_group6.office_space_reservation.domain.credit.entity;

// 크레딧 거래 유형
public enum CreditTransactionType {
    CHARGE, // 크레딧 충전
    RESERVATION_PAYMENT, // 예약 결제
    RESERVATION_REFUND, // 예약 취소 반환
    PRO_SUBSCRIPTION // Pro 이용권 구매
}
