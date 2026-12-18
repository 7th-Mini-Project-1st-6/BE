package mini_project_group6.office_space_reservation.domain.room.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipment;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationEquipmentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomAvailabilityResponse;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class RoomAvailabilityService {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private static final List<ReservationStatus> OCCUPIED_STATUSES =
            List.of(ReservationStatus.CONFIRMED, ReservationStatus.CHECKED_IN);

    private final RoomRepository roomRepository;
    private final ReservationRepository reservationRepository;
    private final EquipmentRepository equipmentRepository;
    private final ReservationEquipmentRepository reservationEquipmentRepository;
    private final MemberRepository memberRepository;

    @Transactional(readOnly = true)
    public RoomAvailabilityResponse getAvailability(
            Long roomId, LocalDate date, Long excludeReservationId, String username) {

        LocalDateTime now = LocalDateTime.now(KST);

        validateDate(date, now.toLocalDate());
        validateExcludedReservation(excludeReservationId, username);

        Room room =
                roomRepository
                        .findByIdAndIsActiveTrue(roomId)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "회의실을 찾을 수 없습니다."));

        LocalDateTime openAt = date.atTime(9, 0);
        LocalDateTime closeAt = date.atTime(21, 0);

        // 하루 예약 내역을 한 번에 조회
        List<Reservation> reservations =
                reservationRepository
                        .findOverlappingRoomReservations(roomId, openAt, closeAt, OCCUPIED_STATUSES)
                        .stream()
                        .filter(r -> !r.getId().equals(excludeReservationId))
                        .toList();

        List<RoomAvailabilityResponse.Slot> slots = new ArrayList<>();

        // 30분 단위 시간 슬롯 생성
        for (LocalDateTime start = openAt; start.isBefore(closeAt); start = start.plusMinutes(30)) {

            LocalDateTime slotStart = start;
            LocalDateTime slotEnd = start.plusMinutes(30);

            boolean occupied = reservations.stream().anyMatch(r -> overlaps(r, slotStart, slotEnd));

            boolean available = slotStart.isAfter(now) && !occupied;

            slots.add(
                    new RoomAvailabilityResponse.Slot(
                            slotStart.toLocalTime().toString(),
                            slotEnd.toLocalTime().toString(),
                            available));
        }

        // 1인 좌석에는 공용 장비 대여 불가
        List<RoomAvailabilityResponse.EquipmentAvailability> equipments =
                room.getRoomType() == RoomType.SEAT
                        ? List.of()
                        : getEquipmentAvailability(openAt, closeAt, excludeReservationId);

        return new RoomAvailabilityResponse(date, slots, equipments);
    }

    // 시간대별 공용 장비 잔여 수량 계산
    private List<RoomAvailabilityResponse.EquipmentAvailability> getEquipmentAvailability(
            LocalDateTime openAt, LocalDateTime closeAt, Long excludeReservationId) {

        Map<Long, List<ReservationEquipment>> rentalsByEquipment =
                reservationEquipmentRepository
                        .findAllOverlappingEquipmentReservations(openAt, closeAt, OCCUPIED_STATUSES)
                        .stream()
                        .filter(r -> !r.getId().getReservationId().equals(excludeReservationId))
                        .collect(Collectors.groupingBy(r -> r.getId().getEquipmentId()));

        List<RoomAvailabilityResponse.EquipmentAvailability> result = new ArrayList<>();

        for (Equipment equipment : equipmentRepository.findAllByIsActiveTrue()) {

            List<ReservationEquipment> rentals =
                    rentalsByEquipment.getOrDefault(equipment.getId(), List.of());

            List<Integer> remaining = new ArrayList<>();

            for (LocalDateTime start = openAt;
                    start.isBefore(closeAt);
                    start = start.plusMinutes(30)) {

                LocalDateTime slotStart = start;
                LocalDateTime slotEnd = start.plusMinutes(30);

                int used =
                        rentals.stream()
                                .filter(r -> overlaps(r.getReservation(), slotStart, slotEnd))
                                .mapToInt(ReservationEquipment::getQuantity)
                                .sum();

                remaining.add(Math.max(equipment.getTotalQuantity() - used, 0));
            }

            result.add(
                    new RoomAvailabilityResponse.EquipmentAvailability(
                            equipment.getId(),
                            equipment.getName(),
                            equipment.getPricePer30min(),
                            remaining));
        }

        return result;
    }

    // 예약 시간 중첩 여부
    private boolean overlaps(Reservation reservation, LocalDateTime start, LocalDateTime end) {

        return reservation.getStartAt().isBefore(end) && reservation.getEndAt().isAfter(start);
    }

    // 조회 가능 날짜 검증
    private void validateDate(LocalDate date, LocalDate today) {

        if (date == null || date.isBefore(today) || date.isAfter(today.plusDays(14))) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "조회 날짜는 오늘부터 최대 14일 뒤까지 가능합니다.");
        }
    }

    // 예약 변경 시 다른 회원의 예약을 임의로 제외하지 못하도록 검증
    private void validateExcludedReservation(Long reservationId, String username) {

        if (reservationId == null) {
            return;
        }

        if (username == null || username.equals("anonymousUser")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다.");
        }

        Long memberId =
                memberRepository
                        .findByUsername(username)
                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.UNAUTHORIZED, "회원 정보가 없습니다."))
                        .getMemberId();

        reservationRepository
                .findOwnedReservation(reservationId, memberId)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "예약을 찾을 수 없습니다."));
    }
}
