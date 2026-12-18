package mini_project_group6.office_space_reservation.domain.reservation.service;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.payment.entity.PaymentStatus;
import mini_project_group6.office_space_reservation.domain.payment.repository.PaymentRepository;
import mini_project_group6.office_space_reservation.domain.payment.service.PaymentService;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationCreateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationUpdateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@ActiveProfiles("test")
@Tag("integration")
@Transactional
@Isolated
class ReservationPolicyIntegrationTest {

    private static final long INITIAL_CREDIT = 20000L;
    private static final long PAYMENT_AMOUNT = 5000L;
    // 운영정책 기준 시간대
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @Autowired private EntityManager entityManager;
    @Autowired private ReservationService reservationService;
    @Autowired private PaymentService paymentService;
    @Autowired private ReservationRepository reservationRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private RoomRepository roomRepository;

    private Member member;
    private Room room;
    private LocalDateTime startAt;

    @BeforeEach
    void setUp() {

        member = new Member("policy-" + UUID.randomUUID(), "test-password");

        member.restoreCredit(INITIAL_CREDIT);
        memberRepository.saveAndFlush(member);

        room =
                roomRepository.saveAndFlush(
                        new Room(
                                "policy-room-" + UUID.randomUUID(),
                                1,
                                RoomType.MEETING_ROOM,
                                6,
                                2500L,
                                List.of(),
                                "예약 정책 통합 테스트"));

        startAt = LocalDate.now(KST).plusDays(4).atTime(10, 0);
    }

    // 결제 및 예약 확정
    private Long createConfirmedReservation(LocalDateTime start) {

        Reservation reservation =
                reservationRepository.saveAndFlush(
                        new Reservation(
                                member,
                                room,
                                "예약 정책 테스트",
                                2,
                                start,
                                start.plusHours(1),
                                MemberGrade.BASIC,
                                PAYMENT_AMOUNT));

        Long reservationId = reservation.getId();

        paymentService.payReservation(member.getMemberId(), reservationId);

        return reservationId;
    }

    // 예약 시간 변경
    private void updateSchedule(Long reservationId, LocalDateTime newStartAt) {

        ReservationUpdateRequest request =
                new ReservationUpdateRequest(
                        null, null, null, newStartAt, newStartAt.plusHours(1), null);

        reservationService.updateReservation(member.getMemberId(), reservationId, request);
    }

    // 영속성 컨텍스트 초기화 후 DB에서 다시 조회
    private Reservation reloadReservation(Long reservationId) {

        entityManager.flush();
        entityManager.clear();

        return reservationRepository.findById(reservationId).orElseThrow();
    }

    private long getCreditBalance() {

        return memberRepository.findById(member.getMemberId()).orElseThrow().getCreditBalance();
    }

    // 최초 예약 시작 시각이 반환 기준으로 저장되는지 검증
    @Test
    void initialStartAtIsPersisted() {

        Long reservationId = createConfirmedReservation(startAt);

        Reservation saved = reloadReservation(reservationId);

        assertEquals(startAt, saved.getStartAt());
        assertEquals(startAt, saved.getEarliestStartAt());
        assertEquals(ReservationStatus.CONFIRMED, saved.getStatus());
    }

    // 예약을 앞당기면 가장 이른 시작 시각 갱신
    @Test
    void earlierReservationUpdatesRefundReference() {

        Long reservationId = createConfirmedReservation(startAt);

        LocalDateTime earlierStartAt = startAt.minusDays(1);

        updateSchedule(reservationId, earlierStartAt);

        Reservation saved = reloadReservation(reservationId);

        assertEquals(earlierStartAt, saved.getStartAt());
        assertEquals(earlierStartAt, saved.getEarliestStartAt());
        assertEquals(PAYMENT_AMOUNT, saved.getTotalAmount());
        assertEquals(INITIAL_CREDIT - PAYMENT_AMOUNT, getCreditBalance());
    }

    // 여러 번 변경해도 가장 이른 시작 시각 유지
    @Test
    void multipleUpdatesPreserveEarliestStartAt() {

        Long reservationId = createConfirmedReservation(startAt);

        LocalDateTime earlierStartAt = startAt.minusDays(1);
        LocalDateTime laterStartAt = startAt.plusDays(1);

        updateSchedule(reservationId, earlierStartAt);
        reloadReservation(reservationId);

        updateSchedule(reservationId, laterStartAt);

        Reservation saved = reloadReservation(reservationId);

        assertEquals(laterStartAt, saved.getStartAt());
        assertEquals(earlierStartAt, saved.getEarliestStartAt());

        assertEquals(PAYMENT_AMOUNT, saved.getTotalAmount());
        assertEquals(INITIAL_CREDIT - PAYMENT_AMOUNT, getCreditBalance());
    }

    // 기존 예약 시작까지 24시간 미만이면 변경 불가
    @Test
    void cannotUpdateWithin24HoursOfExistingReservation() {

        Long reservationId = createConfirmedReservation(startAt);

        Reservation reservation = reservationRepository.findById(reservationId).orElseThrow();

        // 시작까지 12시간 남은 상황 구성
        ReflectionTestUtils.setField(reservation, "startAt", LocalDateTime.now(KST).plusHours(12));

        ReflectionTestUtils.setField(reservation, "endAt", LocalDateTime.now(KST).plusHours(13));

        reservationRepository.flush();

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> updateSchedule(reservationId, startAt.plusDays(1)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals("기존 예약과 변경 후 예약 모두 시작까지 24시간 이상 남아 있어야 합니다.", exception.getReason());
    }

    // 변경 후 예약 시작까지 24시간 미만이면 변경 불가
    @Test
    void cannotUpdateToStartWithin24Hours() {

        Long reservationId = createConfirmedReservation(startAt);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> updateSchedule(reservationId, LocalDateTime.now(KST).plusHours(12)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals("기존 예약과 변경 후 예약 모두 시작까지 24시간 이상 남아 있어야 합니다.", exception.getReason());
    }

    // 예약 변경 후에도 반환 마감 이전이면 전액 반환
    @Test
    void changedReservationRefundsBeforeDeadline() {

        Long reservationId = createConfirmedReservation(startAt);

        updateSchedule(reservationId, startAt.plusDays(1));

        reloadReservation(reservationId);

        reservationService.cancelReservation(member.getMemberId(), reservationId);

        Reservation saved = reloadReservation(reservationId);

        var payments = paymentRepository.findAllByReservation_Id(reservationId);

        assertEquals(ReservationStatus.CANCELLED, saved.getStatus());
        assertEquals(INITIAL_CREDIT, getCreditBalance());

        assertEquals(1, payments.size());
        assertEquals(PaymentStatus.REFUNDED, payments.get(0).getStatus());
        assertEquals(PAYMENT_AMOUNT, payments.get(0).getRefundedAmount());
    }

    // 현재 예약까지 24시간 이상 남았어도 기존 반환 마감이 지났으면 반환 불가
    @Test
    void postponedReservationDoesNotExtendRefundDeadline() {

        Long reservationId = createConfirmedReservation(startAt);

        LocalDateTime postponedStartAt = startAt.plusDays(1);

        updateSchedule(reservationId, postponedStartAt);

        Reservation reservation = reloadReservation(reservationId);

        // 가장 이른 시작 시각까지 12시간 남은 상황 구성
        ReflectionTestUtils.setField(
                reservation, "earliestStartAt", LocalDateTime.now(KST).plusHours(12));

        reservationRepository.flush();
        entityManager.clear();

        reservationService.cancelReservation(member.getMemberId(), reservationId);

        Reservation saved = reloadReservation(reservationId);

        var payments = paymentRepository.findAllByReservation_Id(reservationId);

        assertEquals(ReservationStatus.CANCELLED, saved.getStatus());

        assertEquals(postponedStartAt, saved.getStartAt());

        assertEquals(INITIAL_CREDIT - PAYMENT_AMOUNT, getCreditBalance());

        assertEquals(1, payments.size());
        assertEquals(PaymentStatus.PAID, payments.get(0).getStatus());
        assertEquals(0L, payments.get(0).getRefundedAmount());
    }

    // Pro 종료 후 무료 좌석 변경 불가
    @Test
    void cannotUpdateFreeSeatAfterProEnds() {

        Room seat =
                roomRepository.saveAndFlush(
                        new Room(
                                "pro-seat-" + UUID.randomUUID(),
                                1,
                                RoomType.SEAT,
                                1,
                                750L,
                                List.of(),
                                "Pro 무료 좌석 테스트"));

        member.activatePro(LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusDays(31));

        Reservation reservation =
                new Reservation(
                        member,
                        seat,
                        "Pro 무료 좌석",
                        1,
                        startAt,
                        startAt.plusHours(1),
                        MemberGrade.PRO,
                        0L);

        reservation.confirm(member.getProStartedAt().plusDays(1));
        reservationRepository.saveAndFlush(reservation);

        // Pro 이용 종료 상황 구성
        member.expireProIfNeeded(LocalDateTime.now(ZoneId.of("Asia/Seoul")));

        memberRepository.flush();

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> updateSchedule(reservation.getId(), startAt.plusDays(1)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        assertEquals("Pro 이용 기간이 종료된 무료 좌석 예약은 변경할 수 없습니다. 취소만 가능합니다.", exception.getReason());
    }

    // Pro 종료 후에도 무료 좌석 취소 가능
    @Test
    void canCancelFreeSeatAfterProEnds() {

        Room seat =
                roomRepository.saveAndFlush(
                        new Room(
                                "pro-seat-" + UUID.randomUUID(),
                                1,
                                RoomType.SEAT,
                                1,
                                750L,
                                List.of(),
                                "Pro 무료 좌석 취소 테스트"));

        member.activatePro(LocalDateTime.now(ZoneId.of("Asia/Seoul")).minusDays(31));

        Reservation reservation =
                new Reservation(
                        member,
                        seat,
                        "Pro 무료 좌석",
                        1,
                        startAt,
                        startAt.plusHours(1),
                        MemberGrade.PRO,
                        0L);

        reservation.confirm(LocalDateTime.now(KST));
        reservationRepository.saveAndFlush(reservation);

        member.changeGrade(MemberGrade.BASIC);
        memberRepository.flush();

        reservationService.cancelReservation(member.getMemberId(), reservation.getId());

        Reservation saved = reloadReservation(reservation.getId());

        assertEquals(ReservationStatus.CANCELLED, saved.getStatus());

        assertEquals(MemberGrade.PRO, saved.getPlanAtBooking());
        assertEquals(INITIAL_CREDIT, getCreditBalance());

        assertTrue(paymentRepository.findAllByReservation_Id(saved.getId()).isEmpty());
    }

    // 스케줄러 실행 전 만료된 Pro 회원에게 Basic 좌석 요금 적용
    @Test
    void expiredProMemberPaysBasicSeatPrice() {

        member.activatePro(LocalDateTime.now(KST).minusDays(31));

        memberRepository.flush();

        assertEquals(MemberGrade.PRO, member.getGrade());

        Room seat =
                roomRepository.saveAndFlush(
                        new Room(
                                "expired-pro-seat-" + UUID.randomUUID(),
                                1,
                                RoomType.SEAT,
                                1,
                                750L,
                                List.of(),
                                "Pro 만료 좌석 테스트"));

        ReservationCreateRequest request = new ReservationCreateRequest();

        ReflectionTestUtils.setField(request, "roomId", seat.getId());
        ReflectionTestUtils.setField(request, "title", "만료 후 좌석 예약");
        ReflectionTestUtils.setField(request, "attendeeCount", 1);
        ReflectionTestUtils.setField(request, "startAt", startAt);
        ReflectionTestUtils.setField(request, "endAt", startAt.plusHours(1));

        var response = reservationService.createReservation(member.getMemberId(), request);

        Reservation saved = reservationRepository.findById(response.getId()).orElseThrow();

        assertEquals(MemberGrade.BASIC, saved.getPlanAtBooking());
        assertEquals(1500L, saved.getTotalAmount());

        assertEquals(ReservationStatus.PENDING_PAYMENT, saved.getStatus());
    }

    // Pro 재가입 이후에도 이전 이용 기간의 무료 예약 변경 제한
    @Test
    void renewedProCannotUpdatePreviousFreeReservation() {

        LocalDateTime now = LocalDateTime.now(KST);

        member.activatePro(now.minusDays(31));

        Room seat =
                roomRepository.saveAndFlush(
                        new Room(
                                "renewed-pro-seat-" + UUID.randomUUID(),
                                1,
                                RoomType.SEAT,
                                1,
                                750L,
                                List.of(),
                                "Pro 재가입 예약 테스트"));

        Reservation reservation =
                new Reservation(
                        member,
                        seat,
                        "이전 Pro 무료 예약",
                        1,
                        startAt,
                        startAt.plusHours(1),
                        MemberGrade.PRO,
                        0L);

        reservation.confirm(member.getProStartedAt().plusDays(1));

        reservationRepository.saveAndFlush(reservation);

        member.expireProIfNeeded(now);
        member.activatePro(now);

        memberRepository.flush();

        assertTrue(member.isProActive(now));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> updateSchedule(reservation.getId(), startAt.plusDays(1)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        assertEquals("Pro 이용 기간이 종료된 무료 좌석 예약은 변경할 수 없습니다. 취소만 가능합니다.", exception.getReason());
    }
}
