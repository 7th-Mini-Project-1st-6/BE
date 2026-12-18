package mini_project_group6.office_space_reservation.domain.room.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomPageResponse;
import mini_project_group6.office_space_reservation.domain.room.dto.RoomResponse;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@ActiveProfiles("test")
@Tag("integration")
@Transactional
@Isolated
class RoomPaginationIntegrationTest {

    @Autowired private RoomService roomService;
    @Autowired private RoomRepository roomRepository;
    @Autowired private ReservationRepository reservationRepository;
    @Autowired private MemberRepository memberRepository;

    private Room roomA;
    private Room roomB;
    private Room roomC;
    private Room seat;
    private Member member;
    private LocalDateTime startAt;
    private LocalDateTime endAt;

    @BeforeEach
    void setUp() {

        // 기존 데이터가 테스트 결과에 영향을 주지 않도록 처리
        roomRepository.findAll().forEach(Room::deactivate);

        roomA = createRoom(RoomType.MEETING_ROOM, 6);
        roomB = createRoom(RoomType.MEETING_ROOM, 10);
        roomC = createRoom(RoomType.MEETING_ROOM, 20);
        seat = createRoom(RoomType.SEAT, 1);

        Room inactiveRoom = createRoom(RoomType.MEETING_ROOM, 6);
        inactiveRoom.deactivate();

        member = memberRepository.save(new Member("test-" + UUID.randomUUID(), "password"));

        startAt = LocalDate.now().plusDays(2).atTime(10, 0);
        endAt = startAt.plusHours(2);

        roomRepository.flush();
    }

    @Test
    void firstPageReturnsRequestedSize() {

        RoomPageResponse response = roomService.getRooms(0, 2);

        assertThat(response.getContent())
                .extracting(RoomResponse::getId)
                .containsExactly(roomA.getId(), roomB.getId());

        assertThat(response.getPage()).isZero();
        assertThat(response.getSize()).isEqualTo(2);
        assertThat(response.getTotalElements()).isEqualTo(4);
        assertThat(response.getTotalPages()).isEqualTo(2);
        assertThat(response.isFirst()).isTrue();
        assertThat(response.isLast()).isFalse();
    }

    @Test
    void secondPageReturnsRemainingRooms() {

        RoomPageResponse response = roomService.getRooms(1, 2);

        assertThat(response.getContent())
                .extracting(RoomResponse::getId)
                .containsExactly(roomC.getId(), seat.getId());

        assertThat(response.isFirst()).isFalse();
        assertThat(response.isLast()).isTrue();
    }

    @Test
    void inactiveRoomsAreExcluded() {

        RoomPageResponse response = roomService.getRooms(0, 100);

        assertThat(response.getTotalElements()).isEqualTo(4);

        assertThat(response.getContent()).allMatch(RoomResponse::isActive);
    }

    @Test
    void outOfRangePageReturnsEmptyContent() {

        RoomPageResponse response = roomService.getRooms(10, 2);

        assertThat(response.getContent()).isEmpty();
        assertThat(response.getTotalElements()).isEqualTo(4);
        assertThat(response.getTotalPages()).isEqualTo(2);
    }

    @Test
    void invalidPageReturnsBadRequest() {

        assertBadRequest(() -> roomService.getRooms(-1, 9));
    }

    @Test
    void invalidPageSizeReturnsBadRequest() {

        assertBadRequest(() -> roomService.getRooms(0, 0));
        assertBadRequest(() -> roomService.getRooms(0, 101));
    }

    @Test
    void confirmedReservationIsExcludedBeforePagination() {

        Reservation reservation = createReservation(roomA);
        reservation.confirm(LocalDateTime.now());
        reservationRepository.saveAndFlush(reservation);

        RoomPageResponse response = roomService.getAvailableRooms(startAt, endAt, 4, null, 0, 1);

        assertThat(response.getContent())
                .extracting(RoomResponse::getId)
                .containsExactly(roomB.getId());

        assertThat(response.getTotalElements()).isEqualTo(2);
        assertThat(response.getTotalPages()).isEqualTo(2);
    }

    @Test
    void pendingPaymentReservationDoesNotBlockRoom() {

        reservationRepository.saveAndFlush(createReservation(roomA));

        RoomPageResponse response = roomService.getAvailableRooms(startAt, endAt, 4, null, 0, 9);

        assertThat(response.getContent())
                .extracting(RoomResponse::getId)
                .containsExactly(roomA.getId(), roomB.getId(), roomC.getId());
    }

    @Test
    void insufficientCapacityIsExcluded() {

        RoomPageResponse response = roomService.getAvailableRooms(startAt, endAt, 10, null, 0, 9);

        assertThat(response.getContent())
                .extracting(RoomResponse::getId)
                .containsExactly(roomB.getId(), roomC.getId());
    }

    @Test
    void durationOverFiveHoursAllowsOnlySeats() {

        RoomPageResponse response =
                roomService.getAvailableRooms(startAt, startAt.plusHours(6), 1, null, 0, 9);

        assertThat(response.getContent())
                .extracting(RoomResponse::getId)
                .containsExactly(seat.getId());
    }

    @Test
    void filtersRoomsByHeadCountBeforePagination() {

        RoomPageResponse response = roomService.getRooms(10, null, 0, 1);

        assertThat(response.getContent())
                .extracting(RoomResponse::getId)
                .containsExactly(roomB.getId());

        assertThat(response.getTotalElements()).isEqualTo(2);
        assertThat(response.getTotalPages()).isEqualTo(2);
    }

    @Test
    void filtersRoomsByNameIgnoringCase() {

        String keyword =
                roomA.getName().substring(0, roomA.getName().length() - 1).toUpperCase(Locale.ROOT);

        RoomPageResponse response = roomService.getRooms(null, keyword, 0, 9);

        assertThat(response.getContent())
                .extracting(RoomResponse::getId)
                .containsExactly(roomA.getId());
    }

    @Test
    void appliesBothSearchConditions() {

        RoomPageResponse response = roomService.getRooms(10, roomA.getName(), 0, 9);

        assertThat(response.getContent()).isEmpty();
        assertThat(response.getTotalElements()).isZero();
    }

    @Test
    void excludesInactiveRoomsFromSearch() {

        RoomPageResponse response = roomService.getRooms(null, "ROOM-", 0, 100);

        assertThat(response.getTotalElements()).isEqualTo(4);
        assertThat(response.getContent()).allMatch(RoomResponse::isActive);
    }

    @Test
    void rejectsInvalidHeadCount() {

        assertBadRequest(() -> roomService.getRooms(0, null, 0, 9));
        assertBadRequest(() -> roomService.getRooms(-1, null, 0, 9));
    }

    private Room createRoom(RoomType roomType, int capacity) {

        return roomRepository.save(
                new Room(
                        "room-" + UUID.randomUUID(),
                        1,
                        roomType,
                        capacity,
                        2500L,
                        List.of(),
                        "페이징 테스트 공간"));
    }

    // 이름 검색 및 페이징
    @Test
    void filtersAvailableRoomsByNameIgnoringCase() {

        String keyword =
                roomB.getName().substring(0, roomB.getName().length() - 1).toUpperCase(Locale.ROOT);

        RoomPageResponse response = roomService.getAvailableRooms(startAt, endAt, 6, keyword, 0, 1);

        assertThat(response.getContent())
                .extracting(RoomResponse::getId)
                .containsExactly(roomB.getId());

        assertThat(response.getTotalElements()).isEqualTo(1);
        assertThat(response.getTotalPages()).isEqualTo(1);
    }

    // 이름과 인원 조건 동시 적용
    @Test
    void appliesBothAvailableRoomSearchConditions() {

        RoomPageResponse response =
                roomService.getAvailableRooms(startAt, endAt, 10, roomA.getName(), 0, 9);

        assertThat(response.getContent()).isEmpty();
        assertThat(response.getTotalElements()).isZero();
    }

    // 이름이 일치해도 예약된 공간은 제외
    @Test
    void excludesReservedRoomMatchingSearchKeyword() {

        Reservation reservation = createReservation(roomA);
        reservation.confirm(LocalDateTime.now());
        reservationRepository.saveAndFlush(reservation);

        RoomPageResponse response =
                roomService.getAvailableRooms(startAt, endAt, 4, roomA.getName(), 0, 9);

        assertThat(response.getContent()).isEmpty();
        assertThat(response.getTotalElements()).isZero();
    }

    private Reservation createReservation(Room room) {

        return new Reservation(
                member, room, "페이징 테스트 예약", 1, startAt, endAt, MemberGrade.BASIC, 10000L);
    }

    private void assertBadRequest(Runnable action) {

        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
