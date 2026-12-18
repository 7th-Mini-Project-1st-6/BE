package mini_project_group6.office_space_reservation.domain.room.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipment;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationEquipmentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class RoomAvailabilityServiceTest {

    @Mock private RoomRepository roomRepository;

    @Mock private ReservationRepository reservationRepository;

    @Mock private EquipmentRepository equipmentRepository;

    @Mock private ReservationEquipmentRepository reservationEquipmentRepository;

    @Mock private MemberRepository memberRepository;

    @InjectMocks private RoomAvailabilityService service;

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @Test
    @DisplayName("예약된 시간과 장비 잔여 수량을 정확히 반환한다")
    void returnsAvailabilityAndEquipmentStock() {

        LocalDate date = LocalDate.now(KST).plusDays(1);

        Room room = mock(Room.class);
        when(room.getRoomType()).thenReturn(RoomType.MEETING_ROOM);

        when(roomRepository.findByIdAndIsActiveTrue(3L)).thenReturn(Optional.of(room));

        Reservation reservation = mock(Reservation.class);
        when(reservation.getId()).thenReturn(1L);
        when(reservation.getStartAt()).thenReturn(date.atTime(10, 0));
        when(reservation.getEndAt()).thenReturn(date.atTime(12, 0));

        var statuses = List.of(ReservationStatus.CONFIRMED, ReservationStatus.CHECKED_IN);

        when(reservationRepository.findOverlappingRoomReservations(
                        3L, date.atTime(9, 0), date.atTime(21, 0), statuses))
                .thenReturn(List.of(reservation));

        Equipment equipment = mock(Equipment.class);
        when(equipment.getId()).thenReturn(1L);
        when(equipment.getName()).thenReturn("빔프로젝터");
        when(equipment.getPricePer30min()).thenReturn(3000L);
        when(equipment.getTotalQuantity()).thenReturn(3);

        when(equipmentRepository.findAllByIsActiveTrue()).thenReturn(List.of(equipment));

        ReservationEquipment rental = new ReservationEquipment(reservation, equipment, 1);

        when(reservationEquipmentRepository.findAllOverlappingEquipmentReservations(
                        date.atTime(9, 0), date.atTime(21, 0), statuses))
                .thenReturn(List.of(rental));

        var result = service.getAvailability(3L, date, null, null);

        assertEquals(24, result.slots().size());
        assertEquals(1, result.equipments().size());
        assertEquals(24, result.equipments().get(0).remaining().size());

        for (int i = 0; i < 24; i++) {

            boolean occupied = i >= 2 && i <= 5;

            assertEquals(!occupied, result.slots().get(i).available());

            assertEquals(occupied ? 2 : 3, result.equipments().get(0).remaining().get(i));
        }
    }

    @Test
    @DisplayName("개인 좌석은 장비 목록을 반환하지 않는다")
    void returnsEmptyEquipmentListForSeat() {

        LocalDate date = LocalDate.now(KST).plusDays(1);

        Room room = mock(Room.class);
        when(room.getRoomType()).thenReturn(RoomType.SEAT);

        when(roomRepository.findByIdAndIsActiveTrue(7L)).thenReturn(Optional.of(room));

        var result = service.getAvailability(7L, date, null, null);

        assertEquals(24, result.slots().size());
        assertTrue(result.equipments().isEmpty());
        assertTrue(result.slots().stream().allMatch(slot -> slot.available()));
    }

    @Test
    @DisplayName("과거 날짜는 조회할 수 없다")
    void rejectsPastDate() {

        LocalDate date = LocalDate.now(KST).minusDays(1);

        var exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.getAvailability(3L, date, null, null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    @Test
    @DisplayName("예약 가능 기간을 초과하면 조회할 수 없다")
    void rejectsDateBeyondBookingLimit() {

        LocalDate date = LocalDate.now(KST).plusDays(15);

        var exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.getAvailability(3L, date, null, null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }
}
