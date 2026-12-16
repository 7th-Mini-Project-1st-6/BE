package mini_project_group6.office_space_reservation.domain.room.service;

import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomCreateRequest;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomResponse;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomUpdateRequest;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class RoomService {

    private final RoomRepository roomRepository;

    // 회의실 등록
    @Transactional
    public RoomResponse createRoom(RoomCreateRequest request) {

        validateCapacity(request.getRoomType(), request.getCapacity());

        if (roomRepository.existsByFloorAndName(request.getFloor(), request.getName())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "같은 층에 동일한 이름의 회의실이 존재합니다.");
        }

        Room room =
                new Room(
                        request.getName(),
                        request.getFloor(),
                        request.getRoomType(),
                        request.getCapacity(),
                        request.getPricePer30min(),
                        request.getFacilities(),
                        request.getDescription());

        Room savedRoom = roomRepository.save(room);

        return toResponse(savedRoom);
    }

    // 회의실 수정
    @Transactional
    public RoomResponse updateRoom(Long roomId, RoomUpdateRequest request) {

        Room room = findActiveRoom(roomId);

        String name = request.getName() != null ? request.getName() : room.getName();

        Integer floor = request.getFloor() != null ? request.getFloor() : room.getFloor();

        RoomType roomType =
                request.getRoomType() != null ? request.getRoomType() : room.getRoomType();

        Integer capacity =
                request.getCapacity() != null ? request.getCapacity() : room.getCapacity();

        validateCapacity(roomType, capacity);

        if (roomRepository.existsByFloorAndNameAndIdNot(floor, name, roomId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "같은 층에 동일한 이름의 회의실이 존재합니다.");
        }

        room.update(
                request.getName(),
                request.getFloor(),
                request.getRoomType(),
                request.getCapacity(),
                request.getPricePer30min(),
                request.getFacilities(),
                request.getDescription());

        roomRepository.flush();

        return toResponse(room);
    }

    // 회의실 삭제 (Soft Delete)
    @Transactional
    public void deleteRoom(Long roomId) {

        Room room = findActiveRoom(roomId);
        room.deactivate();
    }

    // 회의실 목록 조회
    @Transactional(readOnly = true)
    public List<RoomResponse> getRooms() {

        return roomRepository.findAllByIsActiveTrue().stream().map(this::toResponse).toList();
    }

    // 가용 회의실 목록 조회
    @Transactional(readOnly = true)
    public List<RoomResponse> getAvailableRooms(
            LocalDateTime startAt, LocalDateTime endAt, Integer headCount) {

        throw new UnsupportedOperationException("구현 예정");
    }

    // 활성화된 회의실 조회
    private Room findActiveRoom(Long roomId) {

        return roomRepository
                .findByIdAndIsActiveTrue(roomId)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "회의실을 찾을 수 없습니다."));
    }

    // 공간 유형별 수용 인원 검증
    private void validateCapacity(RoomType roomType, Integer capacity) {

        if (capacity == null || capacity <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "수용 인원은 1명 이상이어야 합니다.");
        }

        if (roomType == RoomType.SEAT && capacity != 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "1인 좌석의 수용 인원은 반드시 1명이어야 합니다.");
        }
    }

    // Room Entity → Response DTO
    private RoomResponse toResponse(Room room) {

        return new RoomResponse(
                room.getId(),
                room.getName(),
                room.getFloor(),
                room.getRoomType(),
                room.getCapacity(),
                room.getPricePer30min(),
                room.getFacilities(),
                room.getDescription(),
                room.isActive(),
                room.getCreatedAt(),
                room.getUpdatedAt());
    }
}
