package mini_project_group6.office_space_reservation.domain.reservation.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationEquipmentRequest;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipment;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationEquipmentRepository;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class ReservationEquipmentService {

    private final EquipmentRepository equipmentRepository;
    private final ReservationEquipmentRepository reservationEquipmentRepository;

    private static final List<ReservationStatus> OCCUPIED_STATUSES =
            List.of(ReservationStatus.CONFIRMED, ReservationStatus.CHECKED_IN);

    // 장비 대여 검증
    @Transactional(propagation = Propagation.MANDATORY)
    public List<EquipmentSelection> validateEquipments(
            Room room,
            List<ReservationEquipmentRequest> requests,
            LocalDateTime startAt,
            LocalDateTime endAt,
            Long excludedReservationId) {

        if (requests == null || requests.isEmpty()) {
            return List.of();
        }

        if (room.getRoomType() != RoomType.MEETING_ROOM) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "장비는 회의실 예약 시에만 대여할 수 있습니다.");
        }

        Set<Long> equipmentIds = new HashSet<>();

        for (ReservationEquipmentRequest request : requests) {

            if (request == null
                    || request.equipmentId() == null
                    || request.equipmentId() <= 0
                    || request.quantity() == null
                    || request.quantity() <= 0) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "장비 ID와 대여 수량은 양수여야 합니다.");
            }

            if (!equipmentIds.add(request.equipmentId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "동일한 장비를 중복 신청할 수 없습니다.");
            }
        }

        List<EquipmentSelection> selections = new ArrayList<>();

        // 장비 ID 순서대로 락 획득
        List<ReservationEquipmentRequest> sortedRequests =
                requests.stream()
                        .sorted(Comparator.comparing(ReservationEquipmentRequest::equipmentId))
                        .toList();

        for (ReservationEquipmentRequest request : sortedRequests) {

            Equipment equipment =
                    equipmentRepository
                            .findActiveEquipmentForUpdate(request.equipmentId())
                            .orElseThrow(() ->
                                    new ResponseStatusException(
                                            HttpStatus.NOT_FOUND, "대여 가능한 장비를 찾을 수 없습니다."));

            validateStock(equipment, request.quantity(), startAt, endAt, excludedReservationId);

            selections.add(
                    new EquipmentSelection(
                            equipment, request.quantity(), equipment.getPricePer30min()));
        }

        return selections;
    }

    // 예약 변경 시 장비 검증
    @Transactional(propagation = Propagation.MANDATORY)
    public List<EquipmentSelection> validateUpdatedEquipments(
            Reservation reservation,
            Room room,
            List<ReservationEquipmentRequest> requests,
            LocalDateTime startAt,
            LocalDateTime endAt) {

        List<ReservationEquipment> existingEquipments =
                reservationEquipmentRepository.findAllByReservation_Id(reservation.getId());

        // 장비 목록 생략 시 기존 장비 유지
        List<ReservationEquipmentRequest> targetRequests =
                requests != null
                        ? requests
                        : existingEquipments.stream()
                                .map(item ->
                                        new ReservationEquipmentRequest(
                                                item.getEquipment().getId(), item.getQuantity()))
                                .toList();

        // 기존 장비 단가 조회
        Map<Long, BigDecimal> existingPrices =
                existingEquipments.stream()
                        .collect(
                                Collectors.toMap(
                                        item -> item.getEquipment().getId(),
                                        ReservationEquipment::getUnitPricePer30min));

        // 변경된 시간대의 재고 검증
        List<EquipmentSelection> selections =
                validateEquipments(room, targetRequests, startAt, endAt, reservation.getId());

        // 기존 장비는 예약 당시 단가 유지
        return selections.stream()
                .map(selection ->
                        new EquipmentSelection(
                                selection.equipment(),
                                selection.quantity(),
                                existingPrices.getOrDefault(
                                        selection.equipment().getId(),
                                        selection.unitPricePer30min())))
                .toList();
    }

    // 예약 장비 변경사항 저장
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateEquipments(Reservation reservation, List<EquipmentSelection> selections) {

        Map<Long, ReservationEquipment> existingEquipments =
                reservationEquipmentRepository.findAllByReservation_Id(reservation.getId()).stream()
                        .collect(
                                Collectors.toMap(
                                        item -> item.getEquipment().getId(), Function.identity()));

        for (EquipmentSelection selection : selections) {

            Long equipmentId = selection.equipment().getId();

            ReservationEquipment existing = existingEquipments.remove(equipmentId);

            if (existing != null) {

                // 기존 장비 수량 변경
                existing.updateQuantity(selection.quantity());

            } else {

                // 새로운 장비 추가
                ReservationEquipment newEquipment =
                        new ReservationEquipment(
                                reservation, selection.equipment(), selection.quantity());

                reservationEquipmentRepository.save(newEquipment);
            }
        }

        // 선택 목록에서 제외된 장비 삭제
        reservationEquipmentRepository.deleteAll(existingEquipments.values());
    }

    // 시간대별 장비 재고 검증
    private void validateStock(
            Equipment equipment,
            int requestedQuantity,
            LocalDateTime startAt,
            LocalDateTime endAt,
            Long excludedReservationId) {

        List<ReservationEquipment> overlappingReservations;

        if (excludedReservationId == null) {
            overlappingReservations =
                    reservationEquipmentRepository.findOverlappingEquipmentReservations(
                            equipment.getId(), startAt, endAt, OCCUPIED_STATUSES);
        } else {
            overlappingReservations =
                    reservationEquipmentRepository
                            .findOverlappingEquipmentReservationsExcludingReservation(
                                    equipment.getId(),
                                    excludedReservationId,
                                    startAt,
                                    endAt,
                                    OCCUPIED_STATUSES);
        }

        for (LocalDateTime slotStart = startAt;
                slotStart.isBefore(endAt);
                slotStart = slotStart.plusMinutes(30)) {

            LocalDateTime slotEnd = slotStart.plusMinutes(30);

            long usedQuantity = 0;

            for (ReservationEquipment item : overlappingReservations) {

                if (item.getReservation().getStartAt().isBefore(slotEnd)
                        && item.getReservation().getEndAt().isAfter(slotStart)) {

                    usedQuantity += item.getQuantity();
                }
            }

            if (usedQuantity + requestedQuantity > equipment.getTotalQuantity()) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "장비 재고가 부족합니다: " + equipment.getName());
            }
        }
    }

    // 장비 대여 요금 계산
    public BigDecimal calculateAmount(
            List<EquipmentSelection> selections, LocalDateTime startAt, LocalDateTime endAt) {

        long units = Duration.between(startAt, endAt).toMinutes() / 30;

        BigDecimal totalAmount = BigDecimal.ZERO;

        for (EquipmentSelection selection : selections) {

            BigDecimal amount =
                    selection
                            .unitPricePer30min()
                            .multiply(BigDecimal.valueOf(selection.quantity()))
                            .multiply(BigDecimal.valueOf(units));

            totalAmount = totalAmount.add(amount);
        }

        return totalAmount;
    }

    // 검증된 장비 정보
    public record EquipmentSelection(
            Equipment equipment, Integer quantity, BigDecimal unitPricePer30min) {}
}
