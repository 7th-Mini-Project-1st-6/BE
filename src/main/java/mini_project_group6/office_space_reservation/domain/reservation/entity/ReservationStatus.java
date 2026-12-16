package mini_project_group6.office_space_reservation.domain.reservation.entity;

public enum ReservationStatus {
    PENDING_PAYMENT, // 결제 대기
    CONFIRMED, // 예약 확정
    CHECKED_IN, // 입실
    COMPLETED, // 이용 종료
    CANCELLED, // 예약 취소
    NO_SHOW // 노쇼
}
