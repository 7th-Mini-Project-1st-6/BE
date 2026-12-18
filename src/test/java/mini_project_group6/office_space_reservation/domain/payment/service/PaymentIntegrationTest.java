package mini_project_group6.office_space_reservation.domain.payment.service;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.payment.entity.PaymentStatus;
import mini_project_group6.office_space_reservation.domain.payment.repository.PaymentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipment;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationEquipmentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationService;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

@Tag("integration")
@SpringBootTest
@ActiveProfiles("test")
@Isolated
class PaymentIntegrationTest {

    @Autowired private PaymentService paymentService;
    @Autowired private ReservationService reservationService;

    @Autowired private PaymentRepository paymentRepository;
    @Autowired private ReservationRepository reservationRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private RoomRepository roomRepository;

    @Autowired private EquipmentRepository equipmentRepository;

    @Autowired private ReservationEquipmentRepository reservationEquipmentRepository;

    private static final long INITIAL_CREDIT = 15000L;
    private static final long PAYMENT_AMOUNT = 10000L;

    private final List<Long> memberIds = new ArrayList<>();
    private final List<Long> roomIds = new ArrayList<>();
    private final List<Long> reservationIds = new ArrayList<>();
    private final List<Long> equipmentIds = new ArrayList<>();

    private Member member;
    private Room room;
    private LocalDateTime startAt;

    @BeforeEach
    void setUp() {

        member = createMember(INITIAL_CREDIT);
        room = createRoom();

        startAt =
                LocalDateTime.now()
                        .plusDays(2)
                        .withHour(10)
                        .withMinute(0)
                        .withSecond(0)
                        .withNano(0);
    }

    // 테스트 회원 생성 및 크레딧 지급
    private Member createMember(long credit) {

        Member newMember = new Member("payment-" + UUID.randomUUID(), "test-password");

        newMember.restoreCredit(credit);

        Member savedMember = memberRepository.saveAndFlush(newMember);

        memberIds.add(savedMember.getMemberId());

        return savedMember;
    }

    // 테스트 회의실 생성
    private Room createRoom() {

        Room newRoom =
                roomRepository.saveAndFlush(
                        new Room(
                                "payment-room-" + UUID.randomUUID(),
                                1,
                                RoomType.MEETING_ROOM,
                                4,
                                5000L,
                                List.of(),
                                "결제 통합 테스트"));

        roomIds.add(newRoom.getId());

        return newRoom;
    }

    // 결제 대기 예약 생성
    private Reservation createReservation(
            Member targetMember, Room targetRoom, LocalDateTime start) {

        Reservation reservation =
                new Reservation(
                        targetMember,
                        targetRoom,
                        "결제 통합 테스트",
                        2,
                        start,
                        start.plusHours(1),
                        MemberGrade.BASIC,
                        PAYMENT_AMOUNT);

        Reservation savedReservation = reservationRepository.saveAndFlush(reservation);

        reservationIds.add(savedReservation.getId());

        return savedReservation;
    }

    // 실제 DB의 크레딧 잔액 조회
    private long getCreditBalance(Long memberId) {

        return memberRepository.findById(memberId).orElseThrow().getCreditBalance();
    }

    // 실제 DB의 예약 상태 조회
    private ReservationStatus getReservationStatus(Long reservationId) {

        return reservationRepository.findById(reservationId).orElseThrow().getStatus();
    }

    // 충돌 오류만 정상적인 실패로 처리
    private boolean executeRequest(Runnable request) {

        try {
            request.run();
            return true;

        } catch (ResponseStatusException e) {

            if (e.getStatusCode() == HttpStatus.CONFLICT) {
                return false;
            }

            throw e;
        }
    }

    // 두 요청을 동시에 실행
    private int executeConcurrently(Runnable firstRequest, Runnable secondRequest)
            throws Exception {

        ExecutorService executor = Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<Boolean> first =
                    executor.submit(() -> {
                        ready.countDown();
                        start.await();

                        return executeRequest(firstRequest);
                    });

            Future<Boolean> second =
                    executor.submit(() -> {
                        ready.countDown();
                        start.await();

                        return executeRequest(secondRequest);
                    });

            assertTrue(ready.await(5, TimeUnit.SECONDS));

            start.countDown();

            boolean firstResult = first.get(30, TimeUnit.SECONDS);
            boolean secondResult = second.get(30, TimeUnit.SECONDS);

            return (firstResult ? 1 : 0) + (secondResult ? 1 : 0);

        } finally {

            start.countDown();

            executor.shutdownNow();
            executor.awaitTermination(30, TimeUnit.SECONDS);
        }
    }

    // 결제 실패 시 크레딧과 예약 상태가 유지되는지 확인
    private void assertPaymentRejected(Long reservationId, long expectedBalance) {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> paymentService.payReservation(member.getMemberId(), reservationId));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        assertEquals(expectedBalance, getCreditBalance(member.getMemberId()));

        assertEquals(ReservationStatus.PENDING_PAYMENT, getReservationStatus(reservationId));

        assertTrue(paymentRepository.findAllByReservation_Id(reservationId).isEmpty());
    }

    // 정상 결제 및 DB 반영
    @Test
    void paymentSuccess() {

        Reservation reservation = createReservation(member, room, startAt);

        var response = paymentService.payReservation(member.getMemberId(), reservation.getId());

        assertEquals(PaymentStatus.PAID, response.getStatus());

        assertEquals(5000L, getCreditBalance(member.getMemberId()));

        assertEquals(ReservationStatus.CONFIRMED, getReservationStatus(reservation.getId()));

        var payments = paymentRepository.findAllByReservation_Id(reservation.getId());

        assertEquals(1, payments.size());
        assertEquals(PAYMENT_AMOUNT, payments.get(0).getAmount());
    }

    // 동일 예약 동시 결제 시 한 건만 성공
    @Test
    void preventDuplicateConcurrentPayment() throws Exception {

        Reservation reservation = createReservation(member, room, startAt);

        Long memberId = member.getMemberId();
        Long reservationId = reservation.getId();

        int successCount =
                executeConcurrently(
                        () -> paymentService.payReservation(memberId, reservationId),
                        () -> paymentService.payReservation(memberId, reservationId));

        assertEquals(1, successCount);
        assertEquals(5000L, getCreditBalance(memberId));

        assertEquals(ReservationStatus.CONFIRMED, getReservationStatus(reservationId));

        assertEquals(1, paymentRepository.findAllByReservation_Id(reservationId).size());
    }

    // 동일 회원의 여러 예약 동시 결제 시 잔액 초과 방지
    @Test
    void preventConcurrentCreditOverspending() throws Exception {

        Reservation first = createReservation(member, room, startAt);

        Reservation second = createReservation(member, room, startAt.plusHours(2));

        Long memberId = member.getMemberId();

        int successCount =
                executeConcurrently(
                        () -> paymentService.payReservation(memberId, first.getId()),
                        () -> paymentService.payReservation(memberId, second.getId()));

        assertEquals(1, successCount);
        assertEquals(5000L, getCreditBalance(memberId));

        long confirmedCount =
                List.of(first.getId(), second.getId()).stream()
                        .filter(id -> getReservationStatus(id) == ReservationStatus.CONFIRMED)
                        .count();

        assertEquals(1L, confirmedCount);

        long paymentCount =
                List.of(first.getId(), second.getId()).stream()
                        .mapToLong(id -> paymentRepository.findAllByReservation_Id(id).size())
                        .sum();

        assertEquals(1L, paymentCount);
    }

    // 서로 다른 회원의 동일 회의실 동시 결제
    @Test
    void preventConcurrentRoomDoubleBooking() throws Exception {

        Member secondMember = createMember(INITIAL_CREDIT);

        Reservation first = createReservation(member, room, startAt);

        Reservation second = createReservation(secondMember, room, startAt);

        int successCount =
                executeConcurrently(
                        () -> paymentService.payReservation(member.getMemberId(), first.getId()),
                        () ->
                                paymentService.payReservation(
                                        secondMember.getMemberId(), second.getId()));

        assertEquals(1, successCount);

        for (Reservation reservation : List.of(first, second)) {

            Long memberId =
                    reservation.getId().equals(first.getId())
                            ? member.getMemberId()
                            : secondMember.getMemberId();

            var payments = paymentRepository.findAllByReservation_Id(reservation.getId());

            if (getReservationStatus(reservation.getId()) == ReservationStatus.CONFIRMED) {

                assertEquals(5000L, getCreditBalance(memberId));
                assertEquals(1, payments.size());
                assertEquals(PaymentStatus.PAID, payments.get(0).getStatus());

            } else {

                assertEquals(
                        ReservationStatus.PENDING_PAYMENT,
                        getReservationStatus(reservation.getId()));

                assertEquals(INITIAL_CREDIT, getCreditBalance(memberId));
                assertTrue(payments.isEmpty());
            }
        }
    }

    // 크레딧 차감 이후 예약 확정 실패 시 전체 롤백
    @Test
    void rollbackCreditWhenConfirmationFails() {

        Member secondMember = createMember(INITIAL_CREDIT);

        Reservation first = createReservation(member, room, startAt);

        Reservation second = createReservation(secondMember, room, startAt);

        paymentService.payReservation(member.getMemberId(), first.getId());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                paymentService.payReservation(
                                        secondMember.getMemberId(), second.getId()));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        assertEquals(INITIAL_CREDIT, getCreditBalance(secondMember.getMemberId()));

        assertEquals(ReservationStatus.PENDING_PAYMENT, getReservationStatus(second.getId()));

        assertTrue(paymentRepository.findAllByReservation_Id(second.getId()).isEmpty());
    }

    // 동일 예약 동시 취소 시 중복 환불 방지
    @Test
    void preventDuplicateConcurrentRefund() throws Exception {

        Reservation reservation = createReservation(member, room, startAt);

        Long memberId = member.getMemberId();
        Long reservationId = reservation.getId();

        paymentService.payReservation(memberId, reservationId);

        assertEquals(5000L, getCreditBalance(memberId));

        int successCount =
                executeConcurrently(
                        () -> reservationService.cancelReservation(memberId, reservationId),
                        () -> reservationService.cancelReservation(memberId, reservationId));

        assertEquals(1, successCount);

        assertEquals(INITIAL_CREDIT, getCreditBalance(memberId));

        assertEquals(ReservationStatus.CANCELLED, getReservationStatus(reservationId));

        var payments = paymentRepository.findAllByReservation_Id(reservationId);

        assertEquals(1, payments.size());
        assertEquals(PaymentStatus.REFUNDED, payments.get(0).getStatus());
        assertEquals(PAYMENT_AMOUNT, payments.get(0).getRefundedAmount());
    }

    // 결제와 취소 동시 요청 시 데이터 일관성 유지
    @Test
    void concurrentPaymentAndCancellation() throws Exception {

        Reservation reservation = createReservation(member, room, startAt);

        Long memberId = member.getMemberId();
        Long reservationId = reservation.getId();

        int successCount =
                executeConcurrently(
                        () -> paymentService.payReservation(memberId, reservationId),
                        () -> reservationService.cancelReservation(memberId, reservationId));

        assertEquals(ReservationStatus.CANCELLED, getReservationStatus(reservationId));

        assertEquals(INITIAL_CREDIT, getCreditBalance(memberId));

        var payments = paymentRepository.findAllByReservation_Id(reservationId);

        if (payments.isEmpty()) {
            // 취소가 먼저 완료된 경우
            assertEquals(1, successCount);

        } else {
            // 결제 이후 취소 및 전액 환불된 경우
            assertEquals(2, successCount);
            assertEquals(1, payments.size());
            assertEquals(PaymentStatus.REFUNDED, payments.get(0).getStatus());
            assertEquals(PAYMENT_AMOUNT, payments.get(0).getRefundedAmount());
        }
    }

    // 회원 등급이 변경되어도 요금이 같으면 정상 결제
    @Test
    void paymentStoresGradeAtConfirmation() {

        Reservation reservation = createReservation(member, room, startAt);

        assertEquals(MemberGrade.BASIC, reservation.getPlanAtBooking());

        // 예약 신청 이후 Pro 회원으로 변경
        member.changeGrade(MemberGrade.PRO);
        memberRepository.saveAndFlush(member);

        var payment = paymentService.payReservation(member.getMemberId(), reservation.getId());

        Reservation saved = reservationRepository.findById(reservation.getId()).orElseThrow();

        assertEquals(MemberGrade.PRO, saved.getPlanAtBooking());
        assertEquals(ReservationStatus.CONFIRMED, saved.getStatus());

        assertEquals(PaymentStatus.PAID, payment.getStatus());
        assertEquals(PAYMENT_AMOUNT, payment.getAmount());

        assertEquals(INITIAL_CREDIT - PAYMENT_AMOUNT, getCreditBalance(member.getMemberId()));
    }

    // Basic → Pro 전환으로 좌석 요금이 변경되면 결제 거부
    @Test
    void rejectsPaymentWhenGradeChangesSeatPrice() {

        Room seat =
                roomRepository.saveAndFlush(
                        new Room(
                                "payment-seat-" + UUID.randomUUID(),
                                1,
                                RoomType.SEAT,
                                1,
                                750L,
                                List.of(),
                                "좌석 결제 테스트"));

        roomIds.add(seat.getId());

        Reservation reservation =
                reservationRepository.saveAndFlush(
                        new Reservation(
                                member,
                                seat,
                                "좌석 예약",
                                1,
                                startAt,
                                startAt.plusHours(1),
                                MemberGrade.BASIC,
                                1500L));

        reservationIds.add(reservation.getId());

        member.changeGrade(MemberGrade.PRO);
        memberRepository.saveAndFlush(member);

        assertPaymentRejected(reservation.getId(), INITIAL_CREDIT);
    }

    // 회의실 요금 변경 시 결제 거부
    @Test
    void rejectsPaymentWhenRoomPriceChanges() {

        Reservation reservation = createReservation(member, room, startAt);

        // 30분당 5,000 → 6,000크레딧
        room.update(null, null, null, null, 6000L, null, null);

        roomRepository.saveAndFlush(room);

        assertPaymentRejected(reservation.getId(), INITIAL_CREDIT);
    }

    // 장비 요금 변경 시 결제 거부
    @Test
    void rejectsPaymentWhenEquipmentPriceChanges() {

        Equipment equipment =
                equipmentRepository.saveAndFlush(
                        new Equipment("payment-equipment-" + UUID.randomUUID(), 1000L, 5));

        equipmentIds.add(equipment.getId());

        // 공간 요금 10,000 + 장비 요금 2,000
        Reservation reservation =
                reservationRepository.saveAndFlush(
                        new Reservation(
                                member,
                                room,
                                "장비 결제 테스트",
                                2,
                                startAt,
                                startAt.plusHours(1),
                                MemberGrade.BASIC,
                                12000L));

        reservationIds.add(reservation.getId());

        reservationEquipmentRepository.saveAndFlush(
                new ReservationEquipment(reservation, equipment, 1));

        // 장비 단가 변경
        equipment.update(null, 1500L, null);
        equipmentRepository.saveAndFlush(equipment);

        assertPaymentRejected(reservation.getId(), INITIAL_CREDIT);
    }

    // 잔액 부족 시 예약 확정까지 롤백
    @Test
    void rollsBackConfirmationWhenCreditIsInsufficient() {

        Reservation reservation = createReservation(member, room, startAt);

        // 잔액 15,000 → 5,000크레딧
        member.deductCredit(10000L);
        memberRepository.saveAndFlush(member);

        assertPaymentRejected(reservation.getId(), 5000L);

        Reservation saved = reservationRepository.findById(reservation.getId()).orElseThrow();

        assertNull(saved.getConfirmedAt());
    }

    @AfterEach
    void cleanUp() {

        for (Long reservationId : reservationIds) {

            paymentRepository.deleteAll(paymentRepository.findAllByReservation_Id(reservationId));

            reservationEquipmentRepository.deleteAll(
                    reservationEquipmentRepository.findAllByReservation_Id(reservationId));
        }

        paymentRepository.flush();
        reservationEquipmentRepository.flush();

        reservationRepository.deleteAllById(reservationIds);
        reservationRepository.flush();

        equipmentRepository.deleteAllById(equipmentIds);
        equipmentRepository.flush();

        roomRepository.deleteAllById(roomIds);
        roomRepository.flush();

        memberRepository.deleteAllById(memberIds);
        memberRepository.flush();
    }
}
