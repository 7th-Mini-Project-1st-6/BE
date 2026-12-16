package mini_project_group6.office_space_reservation.domain.equipment.controller;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentCreateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentResponse;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentUpdateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.service.EquipmentService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/equipment")
@RequiredArgsConstructor
public class EquipmentController {

    private final EquipmentService equipmentService;

    // 장비 등록
    @PostMapping
    public ResponseEntity<EquipmentResponse> createEquipment(
            @Valid @RequestBody EquipmentCreateRequest request) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(equipmentService.createEquipment(request));
    }

    // 장비 수정
    @PatchMapping("/{equipmentId}")
    public ResponseEntity<EquipmentResponse> updateEquipment(
            @PathVariable Long equipmentId, @Valid @RequestBody EquipmentUpdateRequest request) {

        return ResponseEntity.ok(equipmentService.updateEquipment(equipmentId, request));
    }

    // 장비 삭제
    @DeleteMapping("/{equipmentId}")
    public ResponseEntity<Void> deleteEquipment(@PathVariable Long equipmentId) {

        equipmentService.deleteEquipment(equipmentId);
        return ResponseEntity.noContent().build();
    }

    // 장비 목록 조회
    @GetMapping
    public ResponseEntity<List<EquipmentResponse>> getEquipmentList() {

        return ResponseEntity.ok(equipmentService.getEquipmentList());
    }
}
