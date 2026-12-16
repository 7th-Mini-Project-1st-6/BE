package mini_project_group6.office_space_reservation.domain.room.repository;

import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomRepository extends JpaRepository<Room, Long> {}
