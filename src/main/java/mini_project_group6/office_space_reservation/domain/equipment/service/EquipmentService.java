package mini_project_group6.office_space_reservation.domain.equipment.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentAvailabilityResponse;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentCreateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentResponse;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentUpdateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipment;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationEquipmentRepository;
import mini_project_group6.office_space_reservation.exception.BusinessException;
import mini_project_group6.office_space_reservation.exception.ErrorCode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class EquipmentService {

    // 재고를 차지하는 예약 상태. 예약할 때 재고를 검사하는 기준과 같다.
    private static final List<ReservationStatus> OCCUPIED_STATUSES =
            List.of(ReservationStatus.CONFIRMED, ReservationStatus.CHECKED_IN);

    // 장비는 회의실과 함께만 빌릴 수 있으므로 회의실 최대 이용 시간을 넘으면 빌릴 수 없다.
    private static final long MAX_MEETING_MINUTES = 300;

    private final EquipmentRepository equipmentRepository;
    private final ReservationEquipmentRepository reservationEquipmentRepository;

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

    // 빈 장비 검색
    @Transactional(readOnly = true)
    public List<EquipmentAvailabilityResponse> getAvailableEquipment(
            LocalDateTime startAt, LocalDateTime endAt, Integer quantity) {

        validateSearchCondition(startAt, endAt, quantity);

        if (Duration.between(startAt, endAt).toMinutes() > MAX_MEETING_MINUTES) {
            return List.of();
        }

        // 검색 시간과 겹치는 대여 내역을 장비별로 묶는다.
        Map<Long, List<ReservationEquipment>> rentalsByEquipment =
                reservationEquipmentRepository
                        .findAllOverlappingEquipmentReservations(startAt, endAt, OCCUPIED_STATUSES)
                        .stream()
                        .collect(Collectors.groupingBy(item -> item.getId().getEquipmentId()));

        return equipmentRepository.findAllByIsActiveTrue().stream()
                .map(equipment -> {
                    int used =
                            maxUsedQuantity(
                                    rentalsByEquipment.getOrDefault(equipment.getId(), List.of()),
                                    startAt,
                                    endAt);
                    int available = Math.max(equipment.getTotalQuantity() - used, 0);
                    return new EquipmentAvailabilityResponse(
                            equipment.getId(),
                            equipment.getName(),
                            equipment.getPricePer30min(),
                            equipment.getTotalQuantity(),
                            available);
                })
                .filter(response -> response.getAvailableQuantity() >= quantity)
                .toList();
    }

    // 30분 구간마다 사용 중인 수량을 더하고, 가장 많이 쓰는 구간의 수량을 돌려준다.
    private int maxUsedQuantity(
            List<ReservationEquipment> rentals, LocalDateTime startAt, LocalDateTime endAt) {

        int max = 0;
        for (LocalDateTime slotStart = startAt;
                slotStart.isBefore(endAt);
                slotStart = slotStart.plusMinutes(30)) {

            LocalDateTime slotEnd = slotStart.plusMinutes(30);
            int used = 0;
            for (ReservationEquipment rental : rentals) {
                if (rental.getReservation().getStartAt().isBefore(slotEnd)
                        && rental.getReservation().getEndAt().isAfter(slotStart)) {
                    used += rental.getQuantity();
                }
            }
            max = Math.max(max, used);
        }
        return max;
    }

    // 빈 장비 검색 조건 검증 (빈 회의실 검색과 같은 규칙과 메시지)
    private void validateSearchCondition(
            LocalDateTime startAt, LocalDateTime endAt, Integer quantity) {

        if (startAt == null || endAt == null || !endAt.isAfter(startAt)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "예약 시간이 올바르지 않습니다.");
        }

        if (quantity == null || quantity <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "대여 수량은 1개 이상이어야 합니다.");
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
                .orElseThrow(() -> new BusinessException(ErrorCode.EQUIPMENT_NOT_FOUND));
    }

    // 중복 확인 직후 다른 요청이 같은 이름을 먼저 저장하면 DB의 UNIQUE 제약에 걸린다.
    private void saveOrThrowDuplicateName(Equipment equipment) {

        try {
            equipmentRepository.saveAndFlush(equipment);
        } catch (DataIntegrityViolationException e) {
            throw duplicateName();
        }
    }

    private BusinessException duplicateName() {

        return new BusinessException(ErrorCode.DUPLICATE_EQUIPMENT);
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
