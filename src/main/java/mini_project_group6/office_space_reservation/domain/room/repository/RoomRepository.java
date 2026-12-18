package mini_project_group6.office_space_reservation.domain.room.repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

    // 같은 층의 회의실명 중복 확인
    boolean existsByFloorAndName(Integer floor, String name);

    // 수정 시 자기 자신을 제외한 중복 확인
    boolean existsByFloorAndNameAndIdNot(Integer floor, String name, Long id);

    // 활성화된 회의실 목록 조회
    List<Room> findAllByIsActiveTrue();

    // 활성화된 회의실 목록 페이징 조회
    Page<Room> findAllByIsActiveTrue(Pageable pageable);

    // 활성화된 공간 중 수용 인원 조건을 충족하는 공간 조회
    List<Room> findAllByIsActiveTrueAndCapacityGreaterThanEqual(Integer capacity);

    // 가용 회의실 목록 페이징 조회
    @Query(
            """
            SELECT r FROM Room r
            WHERE r.isActive = true
            AND r.capacity >= :headCount
            AND (:q IS NULL OR LOCATE(LOWER(:q), LOWER(r.name)) > 0)
            AND (r.roomType = :seatType OR :durationMinutes <= 300)
            AND NOT EXISTS (
                SELECT res.id FROM Reservation res
                WHERE res.room = r
                AND res.status IN :statuses
                AND res.startAt < :endAt
                AND res.endAt > :startAt
            )
            """)
    Page<Room> findAvailableRooms(
            @Param("startAt") LocalDateTime startAt,
            @Param("endAt") LocalDateTime endAt,
            @Param("headCount") Integer headCount,
            @Param("q") String q,
            @Param("durationMinutes") long durationMinutes,
            @Param("seatType") RoomType seatType,
            @Param("statuses") Collection<ReservationStatus> statuses,
            Pageable pageable);

    // 활성화된 회의실 단건 조회
    Optional<Room> findByIdAndIsActiveTrue(Long id);

    // 예약 시 회의실 Pessimistic Lock 적용
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            """
            SELECT r FROM Room r
            WHERE r.id = :id
            AND r.isActive = true
            """)
    Optional<Room> findActiveRoomForUpdate(@Param("id") Long id);

    // 검색 조건에 따른 활성 공간 페이징 조회
    @Query(
            """
            SELECT r FROM Room r
            WHERE r.isActive = true
            AND (:headCount IS NULL OR r.capacity >= :headCount)
            AND (:q IS NULL OR LOCATE(LOWER(:q), LOWER(r.name)) > 0)
            """)
    Page<Room> searchRooms(
            @Param("headCount") Integer headCount, @Param("q") String q, Pageable pageable);
}
