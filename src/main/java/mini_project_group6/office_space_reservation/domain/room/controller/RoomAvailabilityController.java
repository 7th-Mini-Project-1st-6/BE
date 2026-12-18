package mini_project_group6.office_space_reservation.domain.room.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomAvailabilityResponse;
import mini_project_group6.office_space_reservation.domain.room.service.RoomAvailabilityService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@Tag(name = "회의실")
@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomAvailabilityController {

    private final RoomAvailabilityService roomAvailabilityService;

    @SecurityRequirements
    @Operation(
            summary = "날짜별 예약 가능 시간 조회",
            description =
                    "30분 단위 예약 가능 시간과 장비 잔여 수량을 조회합니다. "
                            + "excludeReservationId 사용 시 본인 인증이 필요합니다.")
    @GetMapping("/{roomId}/availability")
    public ResponseEntity<RoomAvailabilityResponse> getAvailability(
            @PathVariable Long roomId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long excludeReservationId,
            Authentication authentication) {

        String username = authentication == null ? null : authentication.getName();

        return ResponseEntity.ok(
                roomAvailabilityService.getAvailability(
                        roomId, date, excludeReservationId, username));
    }
}
