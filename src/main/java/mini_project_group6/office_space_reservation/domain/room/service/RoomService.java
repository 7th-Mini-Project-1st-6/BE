package mini_project_group6.office_space_reservation.domain.room.service;

import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomCreateRequest;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomResponse;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomUpdateRequest;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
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

        Room room = new Room(request.getRoomType(), request.getCapacity(), request.getPrice());

        Room savedRoom = roomRepository.save(room);

        return toResponse(savedRoom);
    }

    // 회의실 수정
    @Transactional
    public RoomResponse updateRoom(Long roomId, RoomUpdateRequest request) {

        Room room =
                roomRepository
                        .findById(roomId)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "회의실을 찾을 수 없습니다."));

        room.update(request.getRoomType(), request.getCapacity(), request.getPrice());

        return toResponse(room);
    }

    // 회의실 삭제
    @Transactional
    public void deleteRoom(Long roomId) {

        Room room =
                roomRepository
                        .findById(roomId)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "회의실을 찾을 수 없습니다."));

        roomRepository.delete(room);
    }

    // 회의실 목록 조회
    @Transactional(readOnly = true)
    public List<RoomResponse> getRooms() {

        return roomRepository.findAll().stream().map(this::toResponse).toList();
    }

    // 가용 회의실 목록 조회
    public List<RoomResponse> getAvailableRooms(
            LocalDateTime startAt, // 예약 시작 날짜 및 시간
            LocalDateTime endAt, // 예약 종료 날짜 및 시간
            Integer headCount) { // 인원
        throw new UnsupportedOperationException("구현 예정");
    }

    // Room Entity → Response DTO
    private RoomResponse toResponse(Room room) {
        return new RoomResponse(
                room.getRoomId(), room.getRoomType(), room.getCapacity(), room.getPrice());
    }
}
