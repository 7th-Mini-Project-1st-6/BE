package mini_project_group6.office_space_reservation.domain.room.controller;

import jakarta.validation.Valid;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomCreateRequest;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomPageResponse;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomResponse;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomUpdateRequest;
import mini_project_group6.office_space_reservation.domain.room.service.RoomService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {
    private final RoomService roomService;

    // 회의실 등록
    @PostMapping
    public ResponseEntity<RoomResponse> createRoom(@Valid @RequestBody RoomCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(roomService.createRoom(request));
    }

    // 회의실 수정
    @PatchMapping("/{roomId}")
    public ResponseEntity<RoomResponse> updateRoom(
            @PathVariable Long roomId, @Valid @RequestBody RoomUpdateRequest request) {

        return ResponseEntity.ok(roomService.updateRoom(roomId, request));
    }

    // 회의실 삭제
    @DeleteMapping("/{roomId}")
    public ResponseEntity<Void> deleteRoom(@PathVariable Long roomId) {

        roomService.deleteRoom(roomId);
        return ResponseEntity.noContent().build();
    }

    // 회의실 목록 페이징 조회
    @GetMapping
    public ResponseEntity<RoomPageResponse> getRooms(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "9") int size) {

        return ResponseEntity.ok(roomService.getRooms(page, size));
    }

    // 가용 회의실 목록 페이징 조회
    @GetMapping("/available")
    public ResponseEntity<RoomPageResponse> getAvailableRooms(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startAt,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endAt,
            @RequestParam Integer headCount,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "9") int size) {

        return ResponseEntity.ok(
                roomService.getAvailableRooms(startAt, endAt, headCount, page, size));
    }
}
