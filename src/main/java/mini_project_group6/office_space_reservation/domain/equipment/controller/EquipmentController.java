package mini_project_group6.office_space_reservation.domain.equipment.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentAvailabilityResponse;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentCreateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentResponse;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentUpdateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.service.EquipmentService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(name = "장비")
@RestController
@RequestMapping("/api/equipment")
@RequiredArgsConstructor
public class EquipmentController {

    private final EquipmentService equipmentService;

    @Operation(summary = "장비 등록", description = "삭제한 장비와 이름이 같으면 기존 장비를 새 요금과 수량으로 되살립니다.")
    @PostMapping
    public ResponseEntity<EquipmentResponse> createEquipment(
            @Valid @RequestBody EquipmentCreateRequest request) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(equipmentService.createEquipment(request));
    }

    @Operation(summary = "장비 수정", description = "보낸 값만 수정합니다.")
    @PatchMapping("/{equipmentId}")
    public ResponseEntity<EquipmentResponse> updateEquipment(
            @PathVariable Long equipmentId, @Valid @RequestBody EquipmentUpdateRequest request) {

        return ResponseEntity.ok(equipmentService.updateEquipment(equipmentId, request));
    }

    @Operation(summary = "장비 삭제")
    @DeleteMapping("/{equipmentId}")
    public ResponseEntity<Void> deleteEquipment(@PathVariable Long equipmentId) {

        equipmentService.deleteEquipment(equipmentId);
        return ResponseEntity.noContent().build();
    }

    @SecurityRequirements // 로그인 없이 쓸 수 있어 Swagger에서 토큰 없이 호출한다.
    @Operation(summary = "장비 목록 조회", description = "삭제한 장비는 제외합니다.")
    @GetMapping
    public ResponseEntity<List<EquipmentResponse>> getEquipmentList() {

        return ResponseEntity.ok(equipmentService.getEquipmentList());
    }

    @SecurityRequirements // 로그인 없이 쓸 수 있어 Swagger에서 토큰 없이 호출한다.
    @Operation(
            summary = "빈 장비 검색",
            description =
                    "startAt부터 endAt까지 확정·입실 예약에 빌려 간 수량을 빼고, 남은 수량이 quantity 이상인 장비를 조회합니다. 남은 수량은 30분 구간 중 가장 많이 쓰는 구간을 기준으로 계산합니다. 장비는 회의실과 함께 빌리므로 5시간을 넘는 시간대는 빈 목록을 응답합니다.")
    @GetMapping("/available")
    public ResponseEntity<List<EquipmentAvailabilityResponse>> getAvailableEquipment(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startAt,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endAt,
            @RequestParam Integer quantity) {

        return ResponseEntity.ok(equipmentService.getAvailableEquipment(startAt, endAt, quantity));
    }
}
