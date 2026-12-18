package mini_project_group6.office_space_reservation.domain.room.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomCreateRequest;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomPageResponse;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomResponse;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomUpdateRequest;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class RoomService {

    private static final int MAX_PAGE_SIZE = 100;
    private final RoomRepository roomRepository;
    private final ReservationRepository reservationRepository;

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

    // 검색 조건에 따른 회의실 목록 페이징 조회
    @Transactional(readOnly = true)
    public RoomPageResponse getRooms(Integer headCount, String q, int page, int size) {

        if (headCount != null && headCount <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "이용 인원은 1명 이상이어야 합니다.");
        }

        String keyword = q == null || q.isBlank() ? null : q.trim();

        if (headCount == null && keyword == null) {
            return getRooms(page, size);
        }

        Pageable pageable = createPageable(page, size);

        Page<RoomResponse> result =
                roomRepository.searchRooms(headCount, keyword, pageable).map(this::toResponse);

        return new RoomPageResponse(result);
    }

    // 공간 상세 조회
    @Transactional(readOnly = true)
    public RoomResponse getRoom(Long roomId) {

        Room room = findActiveRoom(roomId);

        return toResponse(room);
    }

    // 회의실 목록 페이징 조회
    @Transactional(readOnly = true)
    public RoomPageResponse getRooms(int page, int size) {

        Pageable pageable = createPageable(page, size);

        Page<RoomResponse> result =
                roomRepository.findAllByIsActiveTrue(pageable).map(this::toResponse);

        return new RoomPageResponse(result);
    }

    // 가용 회의실 목록 조회
    @Transactional(readOnly = true)
    public List<RoomResponse> getAvailableRooms(
            LocalDateTime startAt, LocalDateTime endAt, Integer headCount) {

        validateSearchCondition(startAt, endAt, headCount);

        Set<Long> reservedRoomIds =
                new HashSet<>(
                        reservationRepository.findReservedRoomIds(
                                startAt,
                                endAt,
                                List.of(
                                        ReservationStatus.CONFIRMED,
                                        ReservationStatus.CHECKED_IN)));

        long durationMinutes = Duration.between(startAt, endAt).toMinutes();

        return roomRepository.findAllByIsActiveTrueAndCapacityGreaterThanEqual(headCount).stream()
                .filter(room -> !reservedRoomIds.contains(room.getId()))
                .filter(room -> room.getRoomType() == RoomType.SEAT || durationMinutes <= 300)
                .map(this::toResponse)
                .toList();
    }

    // 가용 회의실 목록 페이징 조회
    @Transactional(readOnly = true)
    public RoomPageResponse getAvailableRooms(
            LocalDateTime startAt, LocalDateTime endAt, Integer headCount, int page, int size) {

        validateSearchCondition(startAt, endAt, headCount);

        Pageable pageable = createPageable(page, size);

        long durationMinutes = Duration.between(startAt, endAt).toMinutes();

        Page<RoomResponse> result =
                roomRepository
                        .findAvailableRooms(
                                startAt,
                                endAt,
                                headCount,
                                durationMinutes,
                                RoomType.SEAT,
                                List.of(ReservationStatus.CONFIRMED, ReservationStatus.CHECKED_IN),
                                pageable)
                        .map(this::toResponse);

        return new RoomPageResponse(result);
    }

    // 가용 회의실 검색 조건 검증
    private void validateSearchCondition(
            LocalDateTime startAt, LocalDateTime endAt, Integer headCount) {

        if (startAt == null || endAt == null || !endAt.isAfter(startAt)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약 시간이 올바르지 않습니다.");
        }

        if (headCount == null || headCount <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "이용 인원은 1명 이상이어야 합니다.");
        }

        LocalDateTime now = LocalDateTime.now();

        if (!startAt.isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "이미 시작한 시간대입니다.");
        }

        if (startAt.toLocalDate().isAfter(now.toLocalDate().plusDays(14))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약은 최대 14일 전부터 가능합니다.");
        }

        if (!startAt.toLocalDate().equals(endAt.toLocalDate())
                || startAt.toLocalTime().isBefore(LocalTime.of(9, 0))
                || endAt.toLocalTime().isAfter(LocalTime.of(21, 0))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "운영시간은 09:00부터 21:00까지입니다.");
        }

        if (!isValidTimeUnit(startAt) || !isValidTimeUnit(endAt)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약은 30분 단위로 가능합니다.");
        }
    }

    private boolean isValidTimeUnit(LocalDateTime dateTime) {
        return dateTime.getMinute() % 30 == 0
                && dateTime.getSecond() == 0
                && dateTime.getNano() == 0;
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

    // 페이징 조건 검증 및 생성
    private Pageable createPageable(int page, int size) {

        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지 번호는 0 이상이어야 합니다.");
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지 크기는 1 이상 100 이하여야 합니다.");
        }

        return PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id"));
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
