package mini_project_group6.office_space_reservation.domain.reservation.service;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationCreateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationResponse;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationUpdateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.reservation.scheduler.ReservationScheduler;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@ActiveProfiles("test")
class ReservationStatusServiceTest {

    @Autowired private ReservationStatusService reservationStatusService;

    @Autowired private ReservationRepository reservationRepository;

    @Autowired private MemberRepository memberRepository;

    @Autowired private RoomRepository roomRepository;

    @Autowired private ReservationScheduler reservationScheduler;

    @Autowired private ReservationService reservationService;

    private Member member;
    private Room room;
    private LocalDateTime startAt;

    @BeforeEach
    void setUp() {

        startAt =
                LocalDateTime.now()
                        .plusDays(1)
                        .withHour(10)
                        .withMinute(0)
                        .withSecond(0)
                        .withNano(0);

        member = memberRepository.saveAndFlush(new Member("test-" + UUID.randomUUID(), "password"));

        room =
                roomRepository.saveAndFlush(
                        new Room(
                                "room-" + UUID.randomUUID(),
                                1,
                                RoomType.MEETING_ROOM,
                                4,
                                BigDecimal.valueOf(5000),
                                List.of("화이트보드"),
                                "테스트 회의실"));
    }

    // 노쇼 처리 및 DB 저장
    @Test
    void processNoShow() {

        Reservation reservation = createReservation(startAt);
        LocalDateTime now = startAt.plusMinutes(16);

        reservationStatusService.processNoShow(reservation.getId(), member.getMemberId(), now);

        assertEquals(ReservationStatus.NO_SHOW, findReservation(reservation.getId()).getStatus());

        assertEquals(1, findMember().getNoShowCount());
    }

    // 중복 노쇼 처리 방지
    @Test
    void preventDuplicateNoShow() {

        Reservation reservation = createReservation(startAt);
        LocalDateTime now = startAt.plusMinutes(16);

        reservationStatusService.processNoShow(reservation.getId(), member.getMemberId(), now);

        reservationStatusService.processNoShow(reservation.getId(), member.getMemberId(), now);

        assertEquals(1, findMember().getNoShowCount());
    }

    // 노쇼 3회 누적 및 이용 정지
    @Test
    void suspendMemberAfterThreeNoShows() {

        LocalDateTime now = startAt.plusDays(2).plusMinutes(16);

        for (int i = 0; i < 3; i++) {
            Reservation reservation = createReservation(startAt.plusDays(i));

            reservationStatusService.processNoShow(reservation.getId(), member.getMemberId(), now);
        }

        Member savedMember = findMember();

        assertEquals(3, savedMember.getNoShowCount());

        assertEquals(now.plusHours(168), savedMember.getSuspendedUntil());

        assertEquals(now.plusHours(168).plusHours(720), savedMember.getNoShowResetAt());
    }

    // 이용 완료 처리 및 DB 저장
    @Test
    void processCompletion() {

        Reservation reservation = createReservation(startAt);

        reservation.checkIn(startAt);
        reservationRepository.saveAndFlush(reservation);

        reservationStatusService.processCompletion(reservation.getId(), startAt.plusHours(1));

        assertEquals(ReservationStatus.COMPLETED, findReservation(reservation.getId()).getStatus());

        assertEquals(0, findMember().getNoShowCount());
    }

    // 회원 노쇼 횟수 초기화
    @Test
    void processNoShowReset() {

        LocalDateTime now = startAt.plusDays(2).plusMinutes(16);

        for (int i = 0; i < 3; i++) {
            Reservation reservation = createReservation(startAt.plusDays(i));

            reservationStatusService.processNoShow(reservation.getId(), member.getMemberId(), now);
        }

        LocalDateTime resetAt = findMember().getNoShowResetAt();

        reservationStatusService.processNoShowReset(member.getMemberId(), resetAt);

        Member savedMember = findMember();

        assertEquals(0, savedMember.getNoShowCount());
        assertNull(savedMember.getSuspendedUntil());
        assertNull(savedMember.getNoShowResetAt());
    }

    // 테스트 예약 생성
    private Reservation createReservation(LocalDateTime start) {

        Reservation reservation =
                new Reservation(
                        member,
                        room,
                        "테스트 예약",
                        2,
                        start,
                        start.plusHours(1),
                        MemberGrade.BASIC,
                        BigDecimal.valueOf(10000));

        reservation.confirm(start.minusDays(1));

        return reservationRepository.saveAndFlush(reservation);
    }

    // 예약 조회
    private Reservation findReservation(Long id) {
        return reservationRepository.findById(id).orElseThrow();
    }

    // 회원 조회
    private Member findMember() {
        return memberRepository.findById(member.getMemberId()).orElseThrow();
    }

    // 동시 노쇼 처리 시 중복 누적 방지
    @Test
    void concurrentNoShow() throws Exception {

        Reservation reservation = createReservation(startAt);

        Long reservationId = reservation.getId();
        Long memberId = member.getMemberId();
        LocalDateTime now = startAt.plusMinutes(16);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<?> first =
                    executor.submit(() -> {
                        ready.countDown();
                        start.await();

                        reservationStatusService.processNoShow(reservationId, memberId, now);

                        return null;
                    });

            Future<?> second =
                    executor.submit(() -> {
                        ready.countDown();
                        start.await();

                        reservationStatusService.processNoShow(reservationId, memberId, now);

                        return null;
                    });

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);

            assertEquals(ReservationStatus.NO_SHOW, findReservation(reservationId).getStatus());

            assertEquals(1, findMember().getNoShowCount());

        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    // Scheduler 노쇼 처리
    @Test
    void schedulerNoShow() {

        LocalDateTime pastStart = LocalDateTime.now().minusMinutes(30);

        Reservation reservation = createReservation(pastStart);

        reservationScheduler.processNoShows();

        assertEquals(ReservationStatus.NO_SHOW, findReservation(reservation.getId()).getStatus());

        assertEquals(1, findMember().getNoShowCount());
    }

    // Scheduler 이용 완료 처리
    @Test
    void schedulerCompletion() {

        LocalDateTime pastStart = LocalDateTime.now().minusHours(2);

        Reservation reservation = createReservation(pastStart);

        reservation.checkIn(pastStart);
        reservationRepository.saveAndFlush(reservation);

        reservationScheduler.processCompletions();

        assertEquals(ReservationStatus.COMPLETED, findReservation(reservation.getId()).getStatus());
    }

    // Scheduler 노쇼 횟수 초기화
    @Test
    void schedulerNoShowReset() {

        LocalDateTime past = LocalDateTime.now().minusMonths(2);

        Member savedMember = findMember();

        for (int i = 0; i < 3; i++) {
            savedMember.recordNoShow(past);
        }

        memberRepository.saveAndFlush(savedMember);

        reservationScheduler.processNoShowResets();

        Member resetMember = findMember();

        assertEquals(0, resetMember.getNoShowCount());
        assertNull(resetMember.getSuspendedUntil());
        assertNull(resetMember.getNoShowResetAt());
    }

    // 이용 정지 회원의 예약 신청 제한
    @Test
    void suspendedMemberCannotReserve() {

        Member savedMember = findMember();
        LocalDateTime now = LocalDateTime.now();

        for (int i = 0; i < 3; i++) {
            savedMember.recordNoShow(now);
        }

        memberRepository.saveAndFlush(savedMember);

        ReservationCreateRequest request = new ReservationCreateRequest();

        ReflectionTestUtils.setField(request, "roomId", room.getId());
        ReflectionTestUtils.setField(request, "title", "테스트 예약");
        ReflectionTestUtils.setField(request, "attendeeCount", 2);
        ReflectionTestUtils.setField(request, "startAt", startAt);
        ReflectionTestUtils.setField(request, "endAt", startAt.plusHours(1));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> reservationService.createReservation(member.getMemberId(), request));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        assertEquals("예약 이용 정지 기간입니다.", exception.getReason());
    }

    // 이용 정지 회원의 기존 예약 변경 제한
    @Test
    void suspendedMemberCannotUpdateReservation() {

        Reservation reservation = createReservation(startAt);

        Member savedMember = findMember();
        LocalDateTime now = LocalDateTime.now();

        for (int i = 0; i < 3; i++) {
            savedMember.recordNoShow(now);
        }

        memberRepository.saveAndFlush(savedMember);

        ReservationUpdateRequest request =
                new ReservationUpdateRequest(null, "변경된 예약 제목", null, null, null, null);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                reservationService.updateReservation(
                                        member.getMemberId(), reservation.getId(), request));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        assertEquals("예약 이용 정지 기간입니다.", exception.getReason());
    }

    // 이용 정지 회원의 기존 예약 취소 허용
    @Test
    void suspendedMemberCanCancelReservation() {

        Reservation reservation = createReservation(startAt);

        Member savedMember = findMember();
        LocalDateTime now = LocalDateTime.now();

        for (int i = 0; i < 3; i++) {
            savedMember.recordNoShow(now);
        }

        memberRepository.saveAndFlush(savedMember);

        reservationService.cancelReservation(member.getMemberId(), reservation.getId());

        assertEquals(ReservationStatus.CANCELLED, findReservation(reservation.getId()).getStatus());
    }

    // 이용 정지 회원의 기존 예약 체크인 허용
    @Test
    void suspendedMemberCanCheckInReservation() {

        LocalDateTime checkInTime = LocalDateTime.now();
        Reservation reservation = createReservation(checkInTime);

        Member savedMember = findMember();

        for (int i = 0; i < 3; i++) {
            savedMember.recordNoShow(checkInTime);
        }

        memberRepository.saveAndFlush(savedMember);

        reservationService.checkInReservation(member.getMemberId(), reservation.getId());

        assertEquals(
                ReservationStatus.CHECKED_IN, findReservation(reservation.getId()).getStatus());
    }

    // 이용 정지 회원의 기존 예약 목록 및 상세 조회 허용
    @Test
    void suspendedMemberCanViewReservations() {

        Reservation reservation = createReservation(startAt);

        Member savedMember = findMember();
        LocalDateTime now = LocalDateTime.now();

        for (int i = 0; i < 3; i++) {
            savedMember.recordNoShow(now);
        }

        memberRepository.saveAndFlush(savedMember);

        // 예약 목록 조회
        List<ReservationResponse> reservations =
                reservationService.getReservations(member.getMemberId());

        assertTrue(
                reservations.stream().anyMatch(item -> item.getId().equals(reservation.getId())));

        // 예약 상세 조회
        ReservationResponse response =
                reservationService.getReservation(member.getMemberId(), reservation.getId());

        assertEquals(reservation.getId(), response.getId());
        assertEquals(ReservationStatus.CONFIRMED, response.getStatus());
    }
}
