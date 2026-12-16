package mini_project_group6.office_space_reservation.domain.room.repository;

import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomRepository extends JpaRepository<Room, Long> {

    // 같은 층의 회의실명 중복 확인
    boolean existsByFloorAndName(Integer floor, String name);

    // 수정 시 자기 자신을 제외한 중복 확인
    boolean existsByFloorAndNameAndIdNot(Integer floor, String name, Long id);

    // 활성화된 회의실 목록 조회
    List<Room> findAllByIsActiveTrue();

    // 활성화된 회의실 단건 조회
    Optional<Room> findByIdAndIsActiveTrue(Long id);
}
