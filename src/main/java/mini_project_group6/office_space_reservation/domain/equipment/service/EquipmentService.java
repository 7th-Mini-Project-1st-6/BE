package mini_project_group6.office_space_reservation.domain.equipment.service;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentCreateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentResponse;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentUpdateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class EquipmentService {

    private final EquipmentRepository equipmentRepository;

    // 장비 등록 (삭제된 장비와 이름이 같으면 기존 장비를 되살린다)
    // MariaDB 기본 격리 수준에서는 동시에 되살릴 때 잠금 조회가 오류로 끝나므로 READ_COMMITTED를 쓴다.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public EquipmentResponse createEquipment(EquipmentCreateRequest request) {

        Optional<Equipment> existing = equipmentRepository.findByName(request.getName());

        if (existing.isPresent()) {
            return restoreEquipment(existing.get().getId(), request);
        }

        Equipment equipment =
                new Equipment(
                        request.getName(), request.getPricePer30min(), request.getTotalQuantity());

        saveOrThrowDuplicateName(equipment);

        return toResponse(equipment);
    }

    // 장비 수정
    @Transactional
    public EquipmentResponse updateEquipment(Long equipmentId, EquipmentUpdateRequest request) {

        Equipment equipment = findActiveEquipment(equipmentId);

        if (request.getName() != null
                && equipmentRepository.existsByNameAndIdNot(request.getName(), equipmentId)) {
            throw duplicateName();
        }

        equipment.update(request.getName(), request.getPricePer30min(), request.getTotalQuantity());

        saveOrThrowDuplicateName(equipment);

        return toResponse(equipment);
    }

    // 장비 삭제 (Soft Delete)
    @Transactional
    public void deleteEquipment(Long equipmentId) {

        findActiveEquipment(equipmentId).deactivate();
    }

    // 장비 목록 조회
    @Transactional(readOnly = true)
    public List<EquipmentResponse> getEquipmentList() {

        return equipmentRepository.findAllByIsActiveTrue().stream().map(this::toResponse).toList();
    }

    private EquipmentResponse restoreEquipment(Long equipmentId, EquipmentCreateRequest request) {

        // 이미 활성화된 장비이거나 다른 요청이 먼저 되살렸으면 조회되지 않는다.
        Equipment equipment =
                equipmentRepository
                        .findByIdAndIsActiveFalse(equipmentId)
                        .orElseThrow(this::duplicateName);

        equipment.restore(request.getPricePer30min(), request.getTotalQuantity());
        equipmentRepository.flush();

        return toResponse(equipment);
    }

    // 활성화된 장비 조회
    private Equipment findActiveEquipment(Long equipmentId) {

        return equipmentRepository
                .findByIdAndIsActiveTrue(equipmentId)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "장비를 찾을 수 없습니다."));
    }

    // 중복 확인 직후 다른 요청이 같은 이름을 먼저 저장하면 DB의 UNIQUE 제약에 걸린다.
    private void saveOrThrowDuplicateName(Equipment equipment) {

        try {
            equipmentRepository.saveAndFlush(equipment);
        } catch (DataIntegrityViolationException e) {
            throw duplicateName();
        }
    }

    private ResponseStatusException duplicateName() {

        return new ResponseStatusException(HttpStatus.CONFLICT, "동일한 이름의 장비가 존재합니다.");
    }

    // Equipment Entity → Response DTO
    private EquipmentResponse toResponse(Equipment equipment) {

        return new EquipmentResponse(
                equipment.getId(),
                equipment.getName(),
                equipment.getPricePer30min(),
                equipment.getTotalQuantity(),
                equipment.getCreatedAt(),
                equipment.getUpdatedAt());
    }
}
