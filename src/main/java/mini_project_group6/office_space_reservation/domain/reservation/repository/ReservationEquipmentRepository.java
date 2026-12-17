package mini_project_group6.office_space_reservation.domain.reservation.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipment;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipmentId;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationEquipmentRepository
        extends JpaRepository<ReservationEquipment, ReservationEquipmentId> {

    // 예약별 대여 장비 조회
    @EntityGraph(attributePaths = "equipment")
    List<ReservationEquipment> findAllByReservation_Id(Long reservationId);

    // 여러 예약의 대여 장비 일괄 조회
    @EntityGraph(attributePaths = "equipment")
    List<ReservationEquipment> findAllByReservation_IdIn(Collection<Long> reservationIds);

    // 동일 시간대 장비 예약 내역 조회
    @Query(
            """
            SELECT re FROM ReservationEquipment re
            JOIN FETCH re.reservation r
            WHERE re.equipment.id = :equipmentId
            AND r.status IN :statuses
            AND r.startAt < :endAt
            AND r.endAt > :startAt
            """)
    List<ReservationEquipment> findOverlappingEquipmentReservations(
            @Param("equipmentId") Long equipmentId,
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("statuses") Collection<ReservationStatus> statuses);

    // 빈 장비 검색 시 사용 중인 수량을 계산할 장비 대여 내역 (모든 장비)
    @Query(
            """
            SELECT re FROM ReservationEquipment re
            JOIN FETCH re.reservation r
            WHERE r.status IN :statuses
            AND r.startAt < :endAt
            AND r.endAt > :startAt
            """)
    List<ReservationEquipment> findAllOverlappingEquipmentReservations(
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("statuses") Collection<ReservationStatus> statuses);

    // 기존 예약을 제외한 장비 예약 내역 조회
    @Query(
            """
            SELECT re FROM ReservationEquipment re
            JOIN FETCH re.reservation r
            WHERE re.equipment.id = :equipmentId
            AND r.id <> :reservationId
            AND r.status IN :statuses
            AND r.startAt < :endAt
            AND r.endAt > :startAt
            """)
    List<ReservationEquipment> findOverlappingEquipmentReservationsExcludingReservation(
            @Param("equipmentId") Long equipmentId,
            @Param("reservationId") Long reservationId,
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("statuses") Collection<ReservationStatus> statuses);
}
