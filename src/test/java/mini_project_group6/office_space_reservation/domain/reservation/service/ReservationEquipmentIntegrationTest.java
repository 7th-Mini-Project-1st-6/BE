package mini_project_group6.office_space_reservation.domain.reservation.service;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationCreateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationEquipmentRequest;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationUpdateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipment;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationEquipmentRepository;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationEquipmentService.EquipmentSelection;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ReservationEquipmentIntegrationTest {

    @Autowired private EntityManager entityManager;

    @Autowired private EquipmentRepository equipmentRepository;

    @Autowired private ReservationRepository reservationRepository;

    @Autowired private ReservationEquipmentRepository reservationEquipmentRepository;

    @Autowired private ReservationEquipmentService reservationEquipmentService;

    @Autowired private ReservationService reservationService;

    @Autowired private PlatformTransactionManager transactionManager;

    private Member member;
    private Room room;
    private Equipment equipment;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    // 운영정책 기준 시간대
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @BeforeEach
    void setUp() {

        member = new Member("equipment-" + UUID.randomUUID(), "test-password");

        entityManager.persist(member);

        room =
                new Room(
                        "회의실 테스트-" + UUID.randomUUID(),
                        1,
                        RoomType.MEETING_ROOM,
                        4,
                        5000L,
                        List.of(),
                        "테스트 회의실");

        entityManager.persist(room);

        equipment =
                equipmentRepository.saveAndFlush(
                        new Equipment("프로젝터-" + UUID.randomUUID(), 2000L, 5));

        startAt =
                LocalDateTime.now(KST)
                        .plusDays(2)
                        .withHour(10)
                        .withMinute(0)
                        .withSecond(0)
                        .withNano(0);

        endAt = startAt.plusHours(2);

        entityManager.flush();
    }

    // 장비 대여 예약 생성
    private Reservation createReservation(int quantity, boolean confirmed) {

        Long totalAmount = Long.valueOf(20000L + 8000L * quantity);

        Reservation reservation =
                new Reservation(
                        member,
                        room,
                        "장비 대여 테스트",
                        2,
                        startAt,
                        endAt,
                        MemberGrade.BASIC,
                        totalAmount);

        if (confirmed) {
            reservation.confirm(LocalDateTime.now(KST));
        }

        reservationRepository.saveAndFlush(reservation);

        reservationEquipmentRepository.saveAndFlush(
                new ReservationEquipment(reservation, equipment, quantity));

        return reservation;
    }

    // 예약 신청 요청 생성
    private ReservationCreateRequest createRequest(int quantity) {

        ReservationCreateRequest request = new ReservationCreateRequest();

        ReflectionTestUtils.setField(request, "roomId", room.getId());
        ReflectionTestUtils.setField(request, "title", "장비 연동 테스트");
        ReflectionTestUtils.setField(request, "attendeeCount", 2);
        ReflectionTestUtils.setField(request, "startAt", startAt);
        ReflectionTestUtils.setField(request, "endAt", endAt);

        ReflectionTestUtils.setField(
                request,
                "equipments",
                List.of(new ReservationEquipmentRequest(equipment.getId(), quantity)));

        return request;
    }

    // 장비 재고 검증 및 예약 확정
    private boolean confirmWithEquipment(Long memberId, Long roomId, Long equipmentId) {

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        try {
            transaction.executeWithoutResult(status -> {
                Member targetMember = entityManager.find(Member.class, memberId);

                Room targetRoom = entityManager.find(Room.class, roomId);

                var selections =
                        reservationEquipmentService.validateEquipments(
                                targetRoom,
                                List.of(new ReservationEquipmentRequest(equipmentId, 3)),
                                startAt,
                                endAt,
                                null);

                Reservation reservation =
                        new Reservation(
                                targetMember,
                                targetRoom,
                                "동시 예약 테스트",
                                2,
                                startAt,
                                endAt,
                                MemberGrade.BASIC,
                                44000L);

                reservation.confirm(LocalDateTime.now(KST));

                reservationRepository.saveAndFlush(reservation);

                reservationEquipmentRepository.saveAndFlush(
                        new ReservationEquipment(reservation, selections.get(0).equipment(), 3));
            });

            return true;

        } catch (ResponseStatusException e) {

            if (e.getStatusCode() == HttpStatus.CONFLICT) {
                return false;
            }

            throw e;
        }
    }

    // 장비 대여 정보 DB 저장 및 조회
    @Test
    void saveAndFindReservationEquipment() {

        Reservation reservation = createReservation(2, true);

        Long reservationId = reservation.getId();
        Long equipmentId = equipment.getId();

        entityManager.flush();
        entityManager.clear();

        List<ReservationEquipment> items =
                reservationEquipmentRepository.findAllByReservation_Id(reservationId);

        assertEquals(1, items.size());
        assertEquals(equipmentId, items.get(0).getEquipment().getId());
        assertEquals(2, items.get(0).getQuantity());

        assertEquals(2000L, items.get(0).getUnitPricePer30min());
    }

    // 확정 예약의 장비 점유로 재고 부족
    @Test
    void confirmedReservationOccupiesStock() {

        createReservation(4, true);

        entityManager.flush();
        entityManager.clear();

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                reservationEquipmentService.validateEquipments(
                                        room,
                                        List.of(
                                                new ReservationEquipmentRequest(
                                                        equipment.getId(), 2)),
                                        startAt,
                                        endAt,
                                        null));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }

    // 결제 대기 예약은 장비 재고를 점유하지 않음
    @Test
    void pendingReservationDoesNotOccupyStock() {

        createReservation(5, false);

        entityManager.flush();
        entityManager.clear();

        var selections =
                reservationEquipmentService.validateEquipments(
                        room,
                        List.of(new ReservationEquipmentRequest(equipment.getId(), 5)),
                        startAt,
                        endAt,
                        null);

        assertEquals(1, selections.size());
        assertEquals(5, selections.get(0).quantity());
    }

    // 예약 취소 시 장비 재고 반환
    @Test
    void cancelledReservationReleasesStock() {

        Reservation reservation = createReservation(5, true);

        reservation.cancel(startAt.minusHours(1));

        entityManager.flush();
        entityManager.clear();

        var selections =
                reservationEquipmentService.validateEquipments(
                        room,
                        List.of(new ReservationEquipmentRequest(equipment.getId(), 5)),
                        startAt,
                        endAt,
                        null);

        assertEquals(5, selections.get(0).quantity());

        // 취소된 예약의 장비 대여 내역 유지
        assertEquals(
                1,
                reservationEquipmentRepository.findAllByReservation_Id(reservation.getId()).size());
    }

    // 노쇼 처리 시 장비 재고 반환
    @Test
    void noShowReservationReleasesStock() {

        Reservation reservation = createReservation(5, true);

        assertTrue(reservation.markNoShow(startAt.plusMinutes(16)));

        entityManager.flush();
        entityManager.clear();

        var selections =
                reservationEquipmentService.validateEquipments(
                        room,
                        List.of(new ReservationEquipmentRequest(equipment.getId(), 5)),
                        startAt,
                        endAt,
                        null);

        assertEquals(5, selections.get(0).quantity());

        // 노쇼 예약의 장비 대여 내역 유지
        assertEquals(
                1,
                reservationEquipmentRepository.findAllByReservation_Id(reservation.getId()).size());
    }

    // 이용 완료 시 장비 재고 반환
    @Test
    void completedReservationReleasesStock() {

        Reservation reservation = createReservation(5, true);

        reservation.checkIn(startAt);

        assertTrue(reservation.complete(endAt));

        entityManager.flush();
        entityManager.clear();

        var selections =
                reservationEquipmentService.validateEquipments(
                        room,
                        List.of(new ReservationEquipmentRequest(equipment.getId(), 5)),
                        startAt,
                        endAt,
                        null);

        assertEquals(5, selections.get(0).quantity());

        // 완료된 예약의 장비 대여 내역 유지
        assertEquals(
                1,
                reservationEquipmentRepository.findAllByReservation_Id(reservation.getId()).size());
    }

    // 예약 변경 시 자신의 장비 점유 제외
    @Test
    void excludeOwnReservationFromStock() {

        Reservation reservation = createReservation(5, true);

        entityManager.flush();
        entityManager.clear();

        var selections =
                reservationEquipmentService.validateEquipments(
                        room,
                        List.of(new ReservationEquipmentRequest(equipment.getId(), 5)),
                        startAt,
                        endAt,
                        reservation.getId());

        assertEquals(5, selections.get(0).quantity());
    }

    // 기존 장비 수량 변경 및 DB 반영
    @Test
    void updateEquipmentQuantityInDatabase() {

        Reservation reservation = createReservation(2, false);

        reservationEquipmentService.updateEquipments(
                reservation, List.of(new EquipmentSelection(equipment, 4, 2000L)));

        entityManager.flush();
        entityManager.clear();

        var items = reservationEquipmentRepository.findAllByReservation_Id(reservation.getId());

        assertEquals(1, items.size());
        assertEquals(4, items.get(0).getQuantity());
    }

    // 신규 장비 추가 및 DB 반영
    @Test
    void addEquipmentInDatabase() {

        Reservation reservation = createReservation(2, false);

        Equipment newEquipment =
                equipmentRepository.saveAndFlush(
                        new Equipment("화이트보드-" + UUID.randomUUID(), 1000L, 3));

        reservationEquipmentService.updateEquipments(
                reservation,
                List.of(
                        new EquipmentSelection(equipment, 2, 2000L),
                        new EquipmentSelection(newEquipment, 1, 1000L)));

        entityManager.flush();
        entityManager.clear();

        var items = reservationEquipmentRepository.findAllByReservation_Id(reservation.getId());

        assertEquals(2, items.size());

        assertTrue(
                items.stream()
                        .anyMatch(item ->
                                item.getEquipment().getId().equals(newEquipment.getId())
                                        && item.getQuantity() == 1));
    }

    // 기존 장비 삭제 및 DB 반영
    @Test
    void removeEquipmentFromDatabase() {

        Reservation reservation = createReservation(2, false);

        reservationEquipmentService.updateEquipments(reservation, List.of());

        entityManager.flush();
        entityManager.clear();

        var items = reservationEquipmentRepository.findAllByReservation_Id(reservation.getId());

        assertTrue(items.isEmpty());

        // 장비 대여 내역만 삭제하고 예약과 장비 자체는 유지
        assertTrue(reservationRepository.existsById(reservation.getId()));
        assertTrue(equipmentRepository.existsById(equipment.getId()));
    }

    // 예약 신청 시 공간 및 장비 요금 합산
    @Test
    void createReservationWithEquipment() {

        var response = reservationService.createReservation(member.getMemberId(), createRequest(2));

        assertEquals(ReservationStatus.PENDING_PAYMENT, response.getStatus());

        assertEquals(36000L, response.getTotalAmount());
        assertEquals(1, response.getEquipments().size());
        assertEquals(2, response.getEquipments().get(0).quantity());

        entityManager.flush();
        entityManager.clear();

        assertEquals(
                1, reservationEquipmentRepository.findAllByReservation_Id(response.getId()).size());
    }

    // 장비 수량 증가로 요금이 변경되는 경우 예약 변경 불가
    @Test
    void pendingReservationCannotIncreaseAmount() {

        var created = reservationService.createReservation(member.getMemberId(), createRequest(2));

        ReservationUpdateRequest request =
                new ReservationUpdateRequest(
                        null,
                        null,
                        null,
                        null,
                        null,
                        List.of(new ReservationEquipmentRequest(equipment.getId(), 3)));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                reservationService.updateReservation(
                                        member.getMemberId(), created.getId(), request));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        assertEquals("요금이 달라지는 변경은 할 수 없습니다. 취소한 뒤 다시 예약해 주세요.", exception.getReason());
    }

    // 장비 제거로 요금이 감소하는 경우 예약 변경 불가
    @Test
    void pendingReservationCannotDecreaseAmount() {

        var created = reservationService.createReservation(member.getMemberId(), createRequest(2));

        ReservationUpdateRequest request =
                new ReservationUpdateRequest(null, null, null, null, null, List.of());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                reservationService.updateReservation(
                                        member.getMemberId(), created.getId(), request));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        assertEquals("요금이 달라지는 변경은 할 수 없습니다. 취소한 뒤 다시 예약해 주세요.", exception.getReason());
    }

    // 확정 예약의 요금 변경 제한
    @Test
    void confirmedReservationCannotChangeAmount() {

        Reservation reservation = createReservation(2, true);

        ReservationUpdateRequest request =
                new ReservationUpdateRequest(
                        null,
                        null,
                        null,
                        null,
                        null,
                        List.of(new ReservationEquipmentRequest(equipment.getId(), 3)));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                reservationService.updateReservation(
                                        member.getMemberId(), reservation.getId(), request));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }

    // 동시 장비 예약 확정 시 재고 초과 방지
    @Test
    void concurrentEquipmentReservation() throws Exception {

        Member secondMember = new Member("concurrent-" + UUID.randomUUID(), "test-password");

        entityManager.persist(secondMember);

        Room secondRoom =
                new Room(
                        "동시성 테스트-" + UUID.randomUUID(),
                        1,
                        RoomType.MEETING_ROOM,
                        4,
                        5000L,
                        List.of(),
                        "동시성 테스트 회의실");

        entityManager.persist(secondRoom);
        entityManager.flush();

        Long equipmentId = equipment.getId();
        Long firstMemberId = member.getMemberId();
        Long secondMemberId = secondMember.getMemberId();
        Long firstRoomId = room.getId();
        Long secondRoomId = secondRoom.getId();

        // 다른 스레드에서 테스트 데이터 조회 가능하도록 커밋
        TestTransaction.flagForCommit();
        TestTransaction.end();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch latch = new CountDownLatch(1);

        try {
            Future<Boolean> first =
                    executor.submit(() -> {
                        latch.await();

                        return confirmWithEquipment(firstMemberId, firstRoomId, equipmentId);
                    });

            Future<Boolean> second =
                    executor.submit(() -> {
                        latch.await();

                        return confirmWithEquipment(secondMemberId, secondRoomId, equipmentId);
                    });

            latch.countDown();

            boolean firstResult = first.get(30, TimeUnit.SECONDS);
            boolean secondResult = second.get(30, TimeUnit.SECONDS);

            int successCount = (firstResult ? 1 : 0) + (secondResult ? 1 : 0);

            assertEquals(1, successCount);

            // 실제 DB에 확정된 장비 대여 수량 확인
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            Long usedQuantity =
                    transaction.execute(status ->
                            entityManager
                                    .createQuery(
                                            """
                                            SELECT SUM(re.quantity)
                                            FROM ReservationEquipment re
                                            WHERE re.equipment.id = :equipmentId
                                            """,
                                            Long.class)
                                    .setParameter("equipmentId", equipmentId)
                                    .getSingleResult());

            assertEquals(3L, usedQuantity);

        } finally {

            executor.shutdownNow();
            executor.awaitTermination(30, TimeUnit.SECONDS);

            // 커밋된 테스트 데이터 정리
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            transaction.executeWithoutResult(status -> {
                entityManager
                        .createQuery(
                                """
                                DELETE FROM ReservationEquipment re
                                WHERE re.equipment.id = :equipmentId
                                """)
                        .setParameter("equipmentId", equipmentId)
                        .executeUpdate();

                entityManager
                        .createQuery(
                                """
                                DELETE FROM Reservation r
                                WHERE r.room.id IN :roomIds
                                """)
                        .setParameter("roomIds", List.of(firstRoomId, secondRoomId))
                        .executeUpdate();

                entityManager.remove(entityManager.find(Equipment.class, equipmentId));

                entityManager.remove(entityManager.find(Room.class, firstRoomId));

                entityManager.remove(entityManager.find(Room.class, secondRoomId));

                entityManager.remove(entityManager.find(Member.class, firstMemberId));

                entityManager.remove(entityManager.find(Member.class, secondMemberId));
            });
        }
    }

    // 여러 예약의 장비 목록 조회
    @Test
    void findReservationsWithEquipments() {

        var first = reservationService.createReservation(member.getMemberId(), createRequest(2));

        var second = reservationService.createReservation(member.getMemberId(), createRequest(3));

        ReservationCreateRequest request = createRequest(1);

        ReflectionTestUtils.setField(request, "equipments", List.of());

        var third = reservationService.createReservation(member.getMemberId(), request);

        entityManager.flush();
        entityManager.clear();

        var responses = reservationService.getReservations(member.getMemberId());

        assertEquals(3, responses.size());

        var firstResponse =
                responses.stream()
                        .filter(item -> item.getId().equals(first.getId()))
                        .findFirst()
                        .orElseThrow();

        var secondResponse =
                responses.stream()
                        .filter(item -> item.getId().equals(second.getId()))
                        .findFirst()
                        .orElseThrow();

        var thirdResponse =
                responses.stream()
                        .filter(item -> item.getId().equals(third.getId()))
                        .findFirst()
                        .orElseThrow();

        assertEquals(1, firstResponse.getEquipments().size());
        assertEquals(2, firstResponse.getEquipments().get(0).quantity());

        assertEquals(1, secondResponse.getEquipments().size());
        assertEquals(3, secondResponse.getEquipments().get(0).quantity());

        assertTrue(thirdResponse.getEquipments().isEmpty());
    }

    // 예약 내역이 없는 회원의 목록 조회
    @Test
    void findEmptyReservations() {

        var responses = reservationService.getReservations(member.getMemberId());

        assertTrue(responses.isEmpty());
    }

    // 총요금이 동일한 예약 변경은 허용
    @Test
    void reservationCanBeUpdatedWithoutAmountChange() {

        var created = reservationService.createReservation(member.getMemberId(), createRequest(2));

        ReservationUpdateRequest request =
                new ReservationUpdateRequest(null, "변경된 예약 제목", null, null, null, null);

        var updated =
                reservationService.updateReservation(
                        member.getMemberId(), created.getId(), request);

        assertEquals("변경된 예약 제목", updated.getTitle());
        assertEquals(36000L, updated.getTotalAmount());
        assertEquals(2, updated.getEquipments().get(0).quantity());
    }
}
