package mini_project_group6.office_space_reservation.domain.equipment.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EquipmentRepository extends JpaRepository<Equipment, Long> {

    // 장비명으로 조회 (비활성화된 장비 포함)
    Optional<Equipment> findByName(String name);

    // 수정 시 자기 자신을 제외한 장비명 중복 확인 (비활성화된 장비 포함)
    boolean existsByNameAndIdNot(String name, Long id);

    // 활성화된 장비 목록 조회
    List<Equipment> findAllByIsActiveTrue();

    // 활성화된 장비 단건 조회
    Optional<Equipment> findByIdAndIsActiveTrue(Long id);

    // 비활성화된 장비를 잠그고 조회 (동시에 되살리는 요청은 한 건만 성공하도록)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Equipment> findByIdAndIsActiveFalse(Long id);

    // 장비 예약 시 비관적 락 적용
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            """
            SELECT e FROM Equipment e
            WHERE e.id = :id
            AND e.isActive = true
            """)
    Optional<Equipment> findActiveEquipmentForUpdate(@Param("id") Long id);
}
