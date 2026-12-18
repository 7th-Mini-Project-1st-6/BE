package mini_project_group6.office_space_reservation.domain.reservation.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "reservation",
        indexes = {
            @Index(name = "idx_resv_room_time", columnList = "room_id, start_at, end_at"),
            @Index(name = "idx_resv_member_start", columnList = "member_id, start_at"),
            @Index(name = "idx_resv_status_start", columnList = "status, start_at")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 예약 회원
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "member_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_resv_member"))
    private Member member;

    // 예약 공간
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false, foreignKey = @ForeignKey(name = "fk_resv_room"))
    private Room room;

    // 예약 제목
    @Column(length = 200)
    private String title;

    // 이용 인원
    @Column(name = "attendee_count", nullable = false)
    private Integer attendeeCount = 1;

    // 예약 시작 및 종료 시각
    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    // 최초 예약 및 변경 이력 중 가장 이른 시작 시각
    @Column(name = "earliest_start_at")
    private LocalDateTime earliestStartAt;

    // 예약 상태
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus status;

    // 예약 신청 시점의 등급으로 초기화하며, 예약 확정 시점의 등급으로 고정
    @Enumerated(EnumType.STRING)
    @Column(name = "plan_at_booking", nullable = false, length = 10)
    private MemberGrade planAtBooking;

    // 예약 총 이용 요금
    @Column(name = "total_amount", nullable = false)
    private Long totalAmount;

    // 예약 확정 시각
    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    // 체크인 시각
    @Column(name = "checked_in_at")
    private LocalDateTime checkedInAt;

    // 예약 취소 시각
    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    // 낙관적 락
    @Version
    @Column(nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Reservation(
            Member member,
            Room room,
            String title,
            Integer attendeeCount,
            LocalDateTime startAt,
            LocalDateTime endAt,
            MemberGrade planAtBooking,
            Long totalAmount) {

        this.member = member;
        this.room = room;
        this.title = title;
        this.attendeeCount = attendeeCount;
        this.startAt = startAt;
        this.endAt = endAt;
        this.earliestStartAt = startAt;
        this.planAtBooking = planAtBooking;
        this.totalAmount = totalAmount;
        this.status = ReservationStatus.PENDING_PAYMENT;
    }

    // 예약 확정
    public void confirm(LocalDateTime confirmedAt) {
        if (this.status != ReservationStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("확정할 수 없는 예약 상태입니다.");
        }

        this.status = ReservationStatus.CONFIRMED;
        this.confirmedAt = confirmedAt;
    }

    // 확정 시점의 회원 등급을 저장하여 예약 확정
    public void confirm(LocalDateTime confirmedAt, MemberGrade confirmedGrade) {

        confirm(confirmedAt);
        this.planAtBooking = confirmedGrade;
    }

    // 예약 취소
    public void cancel(LocalDateTime now) {
        if (this.status != ReservationStatus.CONFIRMED
                && this.status != ReservationStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("취소할 수 없는 예약 상태입니다.");
        }

        if (!now.isBefore(this.startAt)) {
            throw new IllegalStateException("예약 시작 이후에는 취소할 수 없습니다.");
        }

        this.status = ReservationStatus.CANCELLED;
        this.cancelledAt = now;
    }

    // 체크인
    public void checkIn(LocalDateTime now) {

        if (this.status != ReservationStatus.CONFIRMED) {
            throw new IllegalStateException("확정된 예약만 체크인할 수 있습니다.");
        }

        if (now.isBefore(this.startAt)) {
            throw new IllegalStateException("예약 시작 전에는 체크인할 수 없습니다.");
        }

        if (now.isAfter(this.startAt.plusMinutes(15))) {
            throw new IllegalStateException("체크인 가능 시간이 지났습니다.");
        }

        this.status = ReservationStatus.CHECKED_IN;
        this.checkedInAt = now;
    }

    // 노쇼 처리
    public boolean markNoShow(LocalDateTime now) {

        if (this.status != ReservationStatus.CONFIRMED
                || !now.isAfter(this.startAt.plusMinutes(15))) {
            return false;
        }

        this.status = ReservationStatus.NO_SHOW;
        return true;
    }

    // 이용 완료 처리
    public boolean complete(LocalDateTime now) {

        if (this.status != ReservationStatus.CHECKED_IN || now.isBefore(this.endAt)) {
            return false;
        }

        this.status = ReservationStatus.COMPLETED;
        return true;
    }

    // 예약 변경
    public void update(
            Room room,
            String title,
            Integer attendeeCount,
            LocalDateTime startAt,
            LocalDateTime endAt,
            Long totalAmount,
            LocalDateTime now) {

        if (this.status != ReservationStatus.CONFIRMED
                && this.status != ReservationStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("변경할 수 없는 예약 상태입니다.");
        }

        // 기존 예약과 변경 후 예약 모두 시작까지 24시간 이상 남아야 함
        LocalDateTime changeDeadline = now.plusHours(24);

        if (this.startAt.isBefore(changeDeadline) || startAt.isBefore(changeDeadline)) {
            throw new IllegalStateException("기존 예약과 변경 후 예약 모두 시작까지 24시간 이상 남아 있어야 합니다.");
        }

        // 가장 이른 예약 시작 시각 유지
        LocalDateTime earliest = getEarliestStartAt();

        this.earliestStartAt = startAt.isBefore(earliest) ? startAt : earliest;

        this.room = room;
        this.title = title;
        this.attendeeCount = attendeeCount;
        this.startAt = startAt;
        this.endAt = endAt;
        this.totalAmount = totalAmount;
    }

    // 크레딧 반환 기준 계산에 사용할 가장 이른 시작 시각
    public LocalDateTime getEarliestStartAt() {
        return earliestStartAt != null ? earliestStartAt : startAt;
    }
}
