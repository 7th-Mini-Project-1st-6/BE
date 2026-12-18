package mini_project_group6.office_space_reservation.domain.room.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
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

@Tag(name = "회의실")
@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    @Operation(summary = "회의실 등록")
    @PostMapping
    public ResponseEntity<RoomResponse> createRoom(@Valid @RequestBody RoomCreateRequest request) {

        return ResponseEntity.status(HttpStatus.CREATED).body(roomService.createRoom(request));
    }

    @Operation(summary = "회의실 수정")
    @PatchMapping("/{roomId}")
    public ResponseEntity<RoomResponse> updateRoom(
            @PathVariable Long roomId, @Valid @RequestBody RoomUpdateRequest request) {

        return ResponseEntity.ok(roomService.updateRoom(roomId, request));
    }

    @Operation(summary = "회의실 삭제", description = "비활성 상태로 바꿔 목록과 검색에서 뺍니다.")
    @DeleteMapping("/{roomId}")
    public ResponseEntity<Void> deleteRoom(@PathVariable Long roomId) {

        roomService.deleteRoom(roomId);
        return ResponseEntity.noContent().build();
    }

    @SecurityRequirements
    @Operation(summary = "회의실 목록 조회", description = "공간 이름과 최소 수용 인원으로 검색하며 페이징하여 조회합니다.")
    @GetMapping
    public ResponseEntity<RoomPageResponse> getRooms(
            @RequestParam(required = false) Integer headCount,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "9") int size) {

        return ResponseEntity.ok(roomService.getRooms(headCount, q, page, size));
    }

    @SecurityRequirements
    @Operation(summary = "공간 상세 조회")
    @GetMapping("/{roomId}")
    public ResponseEntity<RoomResponse> getRoom(@PathVariable Long roomId) {

        return ResponseEntity.ok(roomService.getRoom(roomId));
    }

    @SecurityRequirements
    @Operation(
            summary = "빈 회의실 검색",
            description =
                    "startAt부터 endAt까지 확정·입실 예약과 겹치지 않고, "
                            + "수용 인원이 headCount 이상이며 이름에 q가 포함된 회의실을 페이징하여 조회합니다. "
                            + "회의실(좌석 제외)은 5시간 이하만 검색됩니다.")
    @GetMapping("/available")
    public ResponseEntity<RoomPageResponse> getAvailableRooms(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startAt,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endAt,
            @RequestParam Integer headCount,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "9") int size) {

        return ResponseEntity.ok(
                roomService.getAvailableRooms(startAt, endAt, headCount, q, page, size));
    }
}
