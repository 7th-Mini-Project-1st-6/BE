package mini_project_group6.office_space_reservation.domain.reservation.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationEquipmentRequest;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipment;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationEquipmentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationEquipmentService.EquipmentSelection;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class ReservationEquipmentServiceTest {

    private EquipmentRepository equipmentRepository;
    private ReservationEquipmentRepository reservationEquipmentRepository;
    private ReservationEquipmentService service;

    private Room room;
    private Equipment equipment;
    private LocalDateTime startAt;
    private LocalDateTime endAt;

    @BeforeEach
    void setUp() {

        equipmentRepository = mock(EquipmentRepository.class);

        reservationEquipmentRepository = mock(ReservationEquipmentRepository.class);

        service =
                new ReservationEquipmentService(
                        equipmentRepository, reservationEquipmentRepository);

        room =
                new Room(
                        "회의실 A",
                        1,
                        RoomType.MEETING_ROOM,
                        4,
                        BigDecimal.valueOf(5000),
                        List.of(),
                        "테스트 회의실");

        equipment = mock(Equipment.class);

        when(equipment.getId()).thenReturn(1L);
        when(equipment.getName()).thenReturn("빔프로젝터");
        when(equipment.getTotalQuantity()).thenReturn(5);
        when(equipment.getPricePer30min()).thenReturn(BigDecimal.valueOf(2000));

        when(equipmentRepository.findActiveEquipmentForUpdate(1L))
                .thenReturn(Optional.of(equipment));

        startAt = LocalDateTime.of(2026, 12, 20, 10, 0);
        endAt = startAt.plusHours(2);
    }

    // 기존 장비 대여 예약 생성
    private ReservationEquipment createExistingEquipment(
            LocalDateTime start, LocalDateTime end, int quantity) {

        Reservation reservation = mock(Reservation.class);

        when(reservation.getStartAt()).thenReturn(start);
        when(reservation.getEndAt()).thenReturn(end);

        ReservationEquipment item = mock(ReservationEquipment.class);

        when(item.getReservation()).thenReturn(reservation);
        when(item.getQuantity()).thenReturn(quantity);

        return item;
    }

    // 장비 대여 요금 계산
    @Test
    void calculateEquipmentAmount() {

        List<EquipmentSelection> selections =
                List.of(new EquipmentSelection(equipment, 2, BigDecimal.valueOf(2000)));

        BigDecimal amount = service.calculateAmount(selections, startAt, endAt);

        assertEquals(0, BigDecimal.valueOf(16000).compareTo(amount));
    }

    // 장비 대여가 없는 경우
    @Test
    void noEquipment() {

        List<EquipmentSelection> selections =
                service.validateEquipments(room, List.of(), startAt, endAt, null);

        assertTrue(selections.isEmpty());

        assertEquals(
                0, BigDecimal.ZERO.compareTo(service.calculateAmount(selections, startAt, endAt)));
    }

    // 정상적인 장비 대여 신청
    @Test
    void validEquipmentRequest() {

        List<EquipmentSelection> selections =
                service.validateEquipments(
                        room,
                        List.of(new ReservationEquipmentRequest(1L, 2)),
                        startAt,
                        endAt,
                        null);

        assertEquals(1, selections.size());
        assertEquals(2, selections.get(0).quantity());
    }

    // 1인 좌석 장비 대여 제한
    @Test
    void seatCannotRentEquipment() {

        Room seat =
                new Room("좌석 A", 1, RoomType.SEAT, 1, BigDecimal.valueOf(1000), List.of(), null);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                service.validateEquipments(
                                        seat,
                                        List.of(new ReservationEquipmentRequest(1L, 1)),
                                        startAt,
                                        endAt,
                                        null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    // 중복 장비 신청 방지
    @Test
    void duplicateEquipment() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                service.validateEquipments(
                                        room,
                                        List.of(
                                                new ReservationEquipmentRequest(1L, 1),
                                                new ReservationEquipmentRequest(1L, 2)),
                                        startAt,
                                        endAt,
                                        null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    // 비활성화 또는 존재하지 않는 장비 신청 방지
    @Test
    void unavailableEquipment() {

        when(equipmentRepository.findActiveEquipmentForUpdate(1L)).thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                service.validateEquipments(
                                        room,
                                        List.of(new ReservationEquipmentRequest(1L, 1)),
                                        startAt,
                                        endAt,
                                        null));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }

    // 총 보유 수량 초과 신청 방지
    @Test
    void insufficientStock() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                service.validateEquipments(
                                        room,
                                        List.of(new ReservationEquipmentRequest(1L, 6)),
                                        startAt,
                                        endAt,
                                        null));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }

    // 잘못된 장비 수량 신청 방지
    @Test
    void invalidQuantity() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                service.validateEquipments(
                                        room,
                                        List.of(new ReservationEquipmentRequest(1L, 0)),
                                        startAt,
                                        endAt,
                                        null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    // 기존 예약과 장비 재고가 충돌하는 경우
    @Test
    void overlappingEquipmentStockExceeded() {

        ReservationEquipment existing = createExistingEquipment(startAt, endAt, 4);

        when(reservationEquipmentRepository.findOverlappingEquipmentReservations(
                        eq(1L), eq(startAt), eq(endAt), any()))
                .thenReturn(List.of(existing));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                service.validateEquipments(
                                        room,
                                        List.of(new ReservationEquipmentRequest(1L, 2)),
                                        startAt,
                                        endAt,
                                        null));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }

    // 시간대별 재고를 독립적으로 계산
    @Test
    void stockCalculatedPerTimeSlot() {

        ReservationEquipment first = createExistingEquipment(startAt, startAt.plusHours(1), 3);

        ReservationEquipment second = createExistingEquipment(startAt.plusHours(1), endAt, 3);

        when(reservationEquipmentRepository.findOverlappingEquipmentReservations(
                        eq(1L), eq(startAt), eq(endAt), any()))
                .thenReturn(List.of(first, second));

        List<EquipmentSelection> selections =
                service.validateEquipments(
                        room,
                        List.of(new ReservationEquipmentRequest(1L, 2)),
                        startAt,
                        endAt,
                        null);

        assertEquals(2, selections.get(0).quantity());
    }

    // 재고를 정확히 모두 사용하는 경우
    @Test
    void exactStockAvailable() {

        ReservationEquipment existing = createExistingEquipment(startAt, endAt, 3);

        when(reservationEquipmentRepository.findOverlappingEquipmentReservations(
                        eq(1L), eq(startAt), eq(endAt), any()))
                .thenReturn(List.of(existing));

        List<EquipmentSelection> selections =
                service.validateEquipments(
                        room,
                        List.of(new ReservationEquipmentRequest(1L, 2)),
                        startAt,
                        endAt,
                        null);

        assertEquals(2, selections.get(0).quantity());
    }

    // 예약 변경 시 자신의 장비 점유 제외
    @Test
    void excludeOwnReservation() {

        service.validateEquipments(
                room, List.of(new ReservationEquipmentRequest(1L, 5)), startAt, endAt, 10L);

        verify(reservationEquipmentRepository)
                .findOverlappingEquipmentReservationsExcludingReservation(
                        eq(1L), eq(10L), eq(startAt), eq(endAt), any());
    }

    // 예약 변경 시 기존 장비 단가 유지
    @Test
    void preserveExistingEquipmentPrice() {

        Reservation reservation = mock(Reservation.class);
        when(reservation.getId()).thenReturn(10L);

        ReservationEquipment existing = mock(ReservationEquipment.class);

        when(existing.getEquipment()).thenReturn(equipment);
        when(existing.getQuantity()).thenReturn(1);
        when(existing.getUnitPricePer30min()).thenReturn(BigDecimal.valueOf(1000));

        when(reservationEquipmentRepository.findAllByReservation_Id(10L))
                .thenReturn(List.of(existing));

        List<EquipmentSelection> selections =
                service.validateUpdatedEquipments(
                        reservation,
                        room,
                        List.of(new ReservationEquipmentRequest(1L, 2)),
                        startAt,
                        endAt);

        assertEquals(2, selections.get(0).quantity());

        assertEquals(0, BigDecimal.valueOf(1000).compareTo(selections.get(0).unitPricePer30min()));
    }

    // 예약 변경 시 기존 장비 유지
    @Test
    void keepExistingEquipmentWhenOmitted() {

        Reservation reservation = mock(Reservation.class);
        when(reservation.getId()).thenReturn(10L);

        ReservationEquipment existing = mock(ReservationEquipment.class);

        when(existing.getEquipment()).thenReturn(equipment);
        when(existing.getQuantity()).thenReturn(2);
        when(existing.getUnitPricePer30min()).thenReturn(BigDecimal.valueOf(2000));

        when(reservationEquipmentRepository.findAllByReservation_Id(10L))
                .thenReturn(List.of(existing));

        List<EquipmentSelection> selections =
                service.validateUpdatedEquipments(reservation, room, null, startAt, endAt);

        assertEquals(1, selections.size());
        assertEquals(1L, selections.get(0).equipment().getId());
        assertEquals(2, selections.get(0).quantity());
    }

    // 빈 장비 목록 전달 시 기존 장비 제거
    @Test
    void removeAllEquipments() {

        Reservation reservation = mock(Reservation.class);
        when(reservation.getId()).thenReturn(10L);

        ReservationEquipment existing = mock(ReservationEquipment.class);

        when(existing.getEquipment()).thenReturn(equipment);

        when(reservationEquipmentRepository.findAllByReservation_Id(10L))
                .thenReturn(List.of(existing));

        service.updateEquipments(reservation, List.of());

        verify(reservationEquipmentRepository)
                .deleteAll(
                        argThat(items -> {
                            for (ReservationEquipment item : items) {
                                if (item == existing) {
                                    return true;
                                }
                            }
                            return false;
                        }));
    }

    // 기존 장비 수량 변경
    @Test
    void updateEquipmentQuantity() {

        Reservation reservation = mock(Reservation.class);
        when(reservation.getId()).thenReturn(10L);

        ReservationEquipment existing = mock(ReservationEquipment.class);

        when(existing.getEquipment()).thenReturn(equipment);

        when(reservationEquipmentRepository.findAllByReservation_Id(10L))
                .thenReturn(List.of(existing));

        service.updateEquipments(
                reservation,
                List.of(new EquipmentSelection(equipment, 3, BigDecimal.valueOf(2000))));

        verify(existing).updateQuantity(3);

        verify(reservationEquipmentRepository, never()).save(any(ReservationEquipment.class));
    }

    // 신규 장비 추가
    @Test
    void addNewEquipment() {

        Reservation reservation = mock(Reservation.class);
        when(reservation.getId()).thenReturn(10L);

        when(reservationEquipmentRepository.findAllByReservation_Id(10L)).thenReturn(List.of());

        service.updateEquipments(
                reservation,
                List.of(new EquipmentSelection(equipment, 2, BigDecimal.valueOf(2000))));

        verify(reservationEquipmentRepository)
                .save(
                        argThat(item ->
                                item.getEquipment().getId().equals(1L)
                                        && item.getQuantity() == 2
                                        && item.getUnitPricePer30min()
                                                        .compareTo(BigDecimal.valueOf(2000))
                                                == 0));
    }

    // 빈 장비 요청 시 대여 장비 제거로 처리
    @Test
    void emptyEquipmentRequest() {

        Reservation reservation = mock(Reservation.class);
        when(reservation.getId()).thenReturn(10L);

        ReservationEquipment existing = mock(ReservationEquipment.class);

        when(existing.getEquipment()).thenReturn(equipment);
        when(existing.getUnitPricePer30min()).thenReturn(BigDecimal.valueOf(2000));

        when(reservationEquipmentRepository.findAllByReservation_Id(10L))
                .thenReturn(List.of(existing));

        List<EquipmentSelection> selections =
                service.validateUpdatedEquipments(reservation, room, List.of(), startAt, endAt);

        assertTrue(selections.isEmpty());
    }
}
