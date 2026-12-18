package mini_project_group6.office_space_reservation.domain.reservation.repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    // 회원 본인의 예약 목록 조회
    @Query(
            """
            SELECT r FROM Reservation r
            JOIN FETCH r.room
            WHERE r.member = (
                SELECT m FROM Member m WHERE id(m) = :memberId
            )
            ORDER BY r.startAt DESC
            """)
    List<Reservation> findReservationsByMemberId(@Param("memberId") Long memberId);

    // 회원 본인의 예약 단건 조회
    @Query(
            """
            SELECT r FROM Reservation r
            WHERE r.id = :reservationId
            AND id(r.member) = :memberId
            """)
    Optional<Reservation> findOwnedReservation(
            @Param("reservationId") Long reservationId, @Param("memberId") Long memberId);

    // 회의실 중복 예약 확인
    @Query(
            """
            SELECT COUNT(r) > 0 FROM Reservation r
            WHERE r.room.id = :roomId
            AND r.status IN :statuses
            AND r.startAt < :endAt
            AND r.endAt > :startAt
            """)
    boolean existsOverlappingRoomReservation(
            @Param("roomId") Long roomId,
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("statuses") Collection<ReservationStatus> statuses);

    // 회원 중복 예약 확인
    @Query(
            """
            SELECT COUNT(r) > 0 FROM Reservation r
            WHERE id(r.member) = :memberId
            AND r.status IN :statuses
            AND r.startAt < :endAt
            AND r.endAt > :startAt
            """)
    boolean existsOverlappingMemberReservation(
            @Param("memberId") Long memberId,
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("statuses") Collection<ReservationStatus> statuses);

    // 가용 회의실 조회 시 제외할 공간 ID 목록
    @Query(
            """
            SELECT DISTINCT r.room.id FROM Reservation r
            WHERE r.status IN :statuses
            AND r.startAt < :endAt
            AND r.endAt > :startAt
            """)
    List<Long> findReservedRoomIds(
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("statuses") Collection<ReservationStatus> statuses);

    // 본인 예약 조회하고 Pessimistic Lock 적용하여 동시 수정 방지
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            """
            SELECT r FROM Reservation r
            WHERE r.id = :reservationId
            AND id(r.member) = :memberId
            """)
    Optional<Reservation> findReservationForUpdate(
            @Param("reservationId") Long reservationId, @Param("memberId") Long memberId);

    // 본인 예약을 제외한 회원 중복 예약 검사
    @Query(
            """
            SELECT COUNT(r) > 0 FROM Reservation r
            WHERE id(r.member) = :memberId
            AND r.id <> :reservationId
            AND r.status IN :statuses
            AND r.startAt < :endAt
            AND r.endAt > :startAt
            """)
    boolean existsMemberOverlapExcludingReservation(
            @Param("memberId") Long memberId,
            @Param("reservationId") Long reservationId,
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("statuses") List<ReservationStatus> statuses);

    // 기존 예약을 제외한 공간 중복 예약 검사
    @Query(
            """
            SELECT COUNT(r) > 0 FROM Reservation r
            WHERE id(r.room) = :roomId
            AND r.id <> :reservationId
            AND r.status IN :statuses
            AND r.startAt < :endAt
            AND r.endAt > :startAt
            """)
    boolean existsRoomOverlapExcludingReservation(
            @Param("roomId") Long roomId,
            @Param("reservationId") Long reservationId,
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("statuses") List<ReservationStatus> statuses);

    // 특정 공간의 조회 기간과 겹치는 예약 목록
    @Query(
            """
            SELECT r FROM Reservation r
            WHERE r.room.id = :roomId
            AND r.status IN :statuses
            AND r.startAt < :endAt
            AND r.endAt > :startAt
            """)
    List<Reservation> findOverlappingRoomReservations(
            @Param("roomId") Long roomId,
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("statuses") Collection<ReservationStatus> statuses);

    // 노쇼 처리 대상 조회
    @Query(
            """
            SELECT r.id, r.member.memberId FROM Reservation r
            WHERE r.status = :status
            AND r.startAt < :threshold
            """)
    List<Object[]> findNoShowTargets(
            @Param("status") ReservationStatus status, @Param("threshold") LocalDateTime threshold);

    // 이용 종료 처리 대상 조회
    List<Reservation> findAllByStatusAndEndAtLessThanEqual(
            ReservationStatus status, LocalDateTime threshold);

    // 자동 상태 변경 시 동시 수정 방지
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Reservation r WHERE r.id = :reservationId")
    Optional<Reservation> findByIdForUpdate(@Param("reservationId") Long reservationId);
}
