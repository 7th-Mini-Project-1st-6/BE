package mini_project_group6.office_space_reservation.domain.equipment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.doReturn;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentAvailabilityResponse;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentCreateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentResponse;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentUpdateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationEquipment;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.exception.BusinessException;
import mini_project_group6.office_space_reservation.exception.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.server.ResponseStatusException;

@DataJpaTest
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE) // application-test.yaml의 H2를 쓴다.
@Import(EquipmentService.class)
class EquipmentServiceTest {

    @Autowired private EquipmentService equipmentService;
    @Autowired private TestEntityManager em;
    @MockitoSpyBean private EquipmentRepository equipmentRepository;

    @Test
    @DisplayName("장비를 등록하면 저장된 정보를 반환한다")
    void create() {
        // given
        EquipmentCreateRequest request = createRequest("빔프로젝터", "1000", 3);

        // when
        EquipmentResponse response = equipmentService.createEquipment(request);

        // then
        assertThat(response.getName()).isEqualTo("빔프로젝터");
        assertThat(response.getPricePer30min()).isEqualTo(1000L);
        assertThat(response.getTotalQuantity()).isEqualTo(3);
        assertThat(response.getCreatedAt()).isNotNull();
        assertThat(response.getUpdatedAt()).isNotNull();

        Equipment saved = reload(response.getId());
        assertThat(saved.getName()).isEqualTo("빔프로젝터");
        assertThat(saved.getPricePer30min()).isEqualTo(1000L);
        assertThat(saved.getTotalQuantity()).isEqualTo(3);
    }

    @Test
    @DisplayName("사용 중인 장비와 같은 이름으로 등록하면 중복 예외가 발생한다")
    void createDuplicate() {
        // given
        givenEquipment("빔프로젝터");
        EquipmentCreateRequest request = createRequest("빔프로젝터", "2000", 5);

        // when
        Throwable thrown = catchThrowable(() -> equipmentService.createEquipment(request));

        // then
        assertErrorCode(thrown, ErrorCode.DUPLICATE_EQUIPMENT);
    }

    @Test
    @DisplayName("삭제한 장비와 같은 이름으로 등록하면 기존 장비를 새 요금과 수량으로 되살린다")
    void createRestoresDeleted() {
        // given
        Long deletedId = givenDeletedEquipment("빔프로젝터");
        EquipmentCreateRequest request = createRequest("빔프로젝터", "2000", 5);

        // when
        EquipmentResponse response = equipmentService.createEquipment(request);

        // then
        assertThat(response.getId()).isEqualTo(deletedId);
        assertThat(equipmentRepository.count()).isEqualTo(1);

        Equipment saved = reload(deletedId);
        assertThat(saved.isActive()).isTrue();
        assertThat(saved.getPricePer30min()).isEqualTo(2000L);
        assertThat(saved.getTotalQuantity()).isEqualTo(5);
    }

    @Test
    @DisplayName("보낸 값만 수정하고 나머지는 유지한다")
    void updatePartially() {
        // given
        Long id = givenEquipment("빔프로젝터");
        EquipmentUpdateRequest request = new EquipmentUpdateRequest(null, null, 7);

        // when
        equipmentService.updateEquipment(id, request);

        // then
        Equipment saved = reload(id);
        assertThat(saved.getName()).isEqualTo("빔프로젝터");
        assertThat(saved.getPricePer30min()).isEqualTo(1000L);
        assertThat(saved.getTotalQuantity()).isEqualTo(7);
    }

    @Test
    @DisplayName("자기 이름을 그대로 보내도 수정할 수 있다")
    void updateWithSameName() {
        // given
        Long id = givenEquipment("빔프로젝터");
        EquipmentUpdateRequest request = new EquipmentUpdateRequest("빔프로젝터", 1500L, null);

        // when
        EquipmentResponse response = equipmentService.updateEquipment(id, request);

        // then
        assertThat(response.getPricePer30min()).isEqualTo(1500L);
    }

    @Test
    @DisplayName("다른 장비가 쓰는 이름으로 수정하면 중복 예외가 발생한다")
    void updateToDuplicateName() {
        // given
        givenEquipment("빔프로젝터");
        Long id = givenEquipment("화상회의 캠");
        EquipmentUpdateRequest request = new EquipmentUpdateRequest("빔프로젝터", null, null);

        // when
        Throwable thrown = catchThrowable(() -> equipmentService.updateEquipment(id, request));

        // then
        assertErrorCode(thrown, ErrorCode.DUPLICATE_EQUIPMENT);
    }

    @Test
    @DisplayName("삭제한 장비의 이름으로 수정해도 중복 예외가 발생한다")
    void updateToDeletedName() {
        // given
        givenDeletedEquipment("빔프로젝터");
        Long id = givenEquipment("화상회의 캠");
        EquipmentUpdateRequest request = new EquipmentUpdateRequest("빔프로젝터", null, null);

        // when
        Throwable thrown = catchThrowable(() -> equipmentService.updateEquipment(id, request));

        // then
        assertErrorCode(thrown, ErrorCode.DUPLICATE_EQUIPMENT);
    }

    @Test
    @DisplayName("장비를 삭제하면 DB에는 사용 안 함 상태로 남는다")
    void delete() {
        // given
        Long id = givenEquipment("빔프로젝터");

        // when
        equipmentService.deleteEquipment(id);

        // then
        assertThat(reload(id).isActive()).isFalse();
    }

    @Test
    @DisplayName("목록에는 삭제하지 않은 장비만 나온다")
    void getList() {
        // given
        givenDeletedEquipment("빔프로젝터");
        Long activeId = givenEquipment("화상회의 캠");

        // when
        List<EquipmentResponse> responses = equipmentService.getEquipmentList();

        // then
        assertThat(responses).extracting(EquipmentResponse::getId).containsExactly(activeId);
    }

    @Test
    @DisplayName("없는 장비를 수정하거나 삭제하면 장비 없음 예외가 발생한다")
    void missingEquipment() {
        // given
        Long missingId = -1L;
        EquipmentUpdateRequest request = new EquipmentUpdateRequest(null, null, 1);

        // when
        Throwable onUpdate =
                catchThrowable(() -> equipmentService.updateEquipment(missingId, request));
        Throwable onDelete = catchThrowable(() -> equipmentService.deleteEquipment(missingId));

        // then
        assertErrorCode(onUpdate, ErrorCode.EQUIPMENT_NOT_FOUND);
        assertErrorCode(onDelete, ErrorCode.EQUIPMENT_NOT_FOUND);
    }

    @Test
    @DisplayName("삭제한 장비를 수정하거나 다시 삭제하면 장비 없음 예외가 발생한다")
    void deletedEquipment() {
        // given
        Long deletedId = givenDeletedEquipment("빔프로젝터");
        EquipmentUpdateRequest request = new EquipmentUpdateRequest(null, null, 1);

        // when
        Throwable onUpdate =
                catchThrowable(() -> equipmentService.updateEquipment(deletedId, request));
        Throwable onDelete = catchThrowable(() -> equipmentService.deleteEquipment(deletedId));

        // then
        assertErrorCode(onUpdate, ErrorCode.EQUIPMENT_NOT_FOUND);
        assertErrorCode(onDelete, ErrorCode.EQUIPMENT_NOT_FOUND);
    }

    @Test
    @DisplayName("중복 확인 직후 다른 요청이 같은 이름을 먼저 등록하면 중복 예외가 발생한다")
    void createRace() {
        // given: 다른 요청이 이미 저장했지만, 중복 확인 시점에는 보이지 않았다.
        givenEquipment("빔프로젝터");
        doReturn(Optional.empty()).when(equipmentRepository).findByName("빔프로젝터");
        EquipmentCreateRequest request = createRequest("빔프로젝터", "2000", 5);

        // when
        Throwable thrown = catchThrowable(() -> equipmentService.createEquipment(request));

        // then
        assertErrorCode(thrown, ErrorCode.DUPLICATE_EQUIPMENT);
    }

    @Test
    @DisplayName("삭제한 장비를 다른 요청이 먼저 되살리면 중복 예외가 발생하고 값을 덮어쓰지 않는다")
    void restoreRace() {
        // given: DB에는 이미 되살아나 있지만, 조회 시점에는 삭제 상태로 보였다.
        Long id = givenEquipment("빔프로젝터");
        Equipment stale = reload(id);
        em.detach(stale);
        stale.deactivate();
        doReturn(Optional.of(stale)).when(equipmentRepository).findByName("빔프로젝터");
        EquipmentCreateRequest request = createRequest("빔프로젝터", "2000", 5);

        // when
        Throwable thrown = catchThrowable(() -> equipmentService.createEquipment(request));

        // then
        assertErrorCode(thrown, ErrorCode.DUPLICATE_EQUIPMENT);
        assertThat(reload(id).getPricePer30min()).isEqualTo(1000L);
    }

    @Test
    @DisplayName("중복 확인 직후 다른 요청이 같은 이름을 먼저 쓰면 수정 시 중복 예외가 발생한다")
    void updateRace() {
        // given: 다른 장비가 이미 쓰는 이름이지만, 중복 확인 시점에는 보이지 않았다.
        givenEquipment("빔프로젝터");
        Long id = givenEquipment("화상회의 캠");
        doReturn(false).when(equipmentRepository).existsByNameAndIdNot("빔프로젝터", id);
        EquipmentUpdateRequest request = new EquipmentUpdateRequest("빔프로젝터", null, null);

        // when
        Throwable thrown = catchThrowable(() -> equipmentService.updateEquipment(id, request));

        // then
        assertErrorCode(thrown, ErrorCode.DUPLICATE_EQUIPMENT);
    }

    @Test
    @DisplayName("빈 장비 검색: 예약이 없으면 삭제하지 않은 장비를 보유 수량 그대로 남은 수량으로 응답한다")
    void availableWithoutReservations() {
        // given
        Equipment projector = em.persist(new Equipment("빔프로젝터", 1000L, 3));
        givenDeletedEquipment("화상회의 캠");

        // when
        List<EquipmentAvailabilityResponse> result = searchAvailable(10, 0, 11, 0, 1);

        // then
        assertThat(result)
                .extracting(
                        EquipmentAvailabilityResponse::getId,
                        EquipmentAvailabilityResponse::getTotalQuantity,
                        EquipmentAvailabilityResponse::getAvailableQuantity)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(projector.getId(), 3, 3));
    }

    @Test
    @DisplayName("빈 장비 검색: 확정 예약이 쓰는 수량을 빼고, 요청 수량 이상 남은 장비만 응답한다")
    void availableExcludesRentedQuantity() {
        // given
        Equipment projector = em.persist(new Equipment("빔프로젝터", 1000L, 3));
        Equipment camera = em.persist(new Equipment("화상회의 캠", 1000L, 2));
        rent(projector, 2, time(10, 0), time(11, 0), ReservationStatus.CONFIRMED);

        // when
        List<EquipmentAvailabilityResponse> needOne = searchAvailable(10, 0, 11, 0, 1);
        List<EquipmentAvailabilityResponse> needTwo = searchAvailable(10, 0, 11, 0, 2);

        // then
        assertThat(needOne)
                .extracting(
                        EquipmentAvailabilityResponse::getName,
                        EquipmentAvailabilityResponse::getAvailableQuantity)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("빔프로젝터", 1),
                        org.assertj.core.groups.Tuple.tuple("화상회의 캠", 2));
        assertThat(needTwo)
                .extracting(EquipmentAvailabilityResponse::getId)
                .containsExactly(camera.getId());
    }

    @Test
    @DisplayName("빈 장비 검색: 30분 구간마다 사용량이 다르면 가장 많이 쓰는 구간을 기준으로 남은 수량을 계산한다")
    void availableUsesBusiestSlot() {
        // given: 10:30~11:00에만 2개가 겹치고, 나머지 구간은 1개씩 쓴다.
        Equipment projector = em.persist(new Equipment("빔프로젝터", 1000L, 3));
        rent(projector, 1, time(10, 0), time(11, 0), ReservationStatus.CONFIRMED);
        rent(projector, 1, time(10, 30), time(11, 30), ReservationStatus.CONFIRMED);
        rent(projector, 1, time(11, 30), time(12, 0), ReservationStatus.CONFIRMED);

        // when
        List<EquipmentAvailabilityResponse> result = searchAvailable(10, 0, 12, 0, 1);

        // then
        assertThat(result).singleElement().extracting("availableQuantity").isEqualTo(1);
    }

    @Test
    @DisplayName("빈 장비 검색: 결제 대기·취소 예약과 검색 시간에 겹치지 않는 예약은 세지 않는다")
    void availableIgnoresUnoccupiedReservations() {
        // given
        Equipment projector = em.persist(new Equipment("빔프로젝터", 1000L, 2));
        rent(projector, 2, time(10, 0), time(11, 0), ReservationStatus.PENDING_PAYMENT);
        rent(projector, 2, time(10, 0), time(11, 0), ReservationStatus.CANCELLED);
        rent(projector, 2, time(9, 0), time(10, 0), ReservationStatus.CONFIRMED);
        rent(projector, 2, time(11, 0), time(12, 0), ReservationStatus.CONFIRMED);

        // when
        List<EquipmentAvailabilityResponse> result = searchAvailable(10, 0, 11, 0, 2);

        // then
        assertThat(result).singleElement().extracting("availableQuantity").isEqualTo(2);
    }

    @Test
    @DisplayName("빈 장비 검색: 장비는 회의실과 함께 빌리므로 회의실 최대 이용 시간(5시간)을 넘으면 빈 목록을 응답한다")
    void availableOverMeetingLimit() {
        // given
        em.persist(new Equipment("빔프로젝터", 1000L, 3));

        // when
        List<EquipmentAvailabilityResponse> fiveHours = searchAvailable(9, 0, 14, 0, 1);
        List<EquipmentAvailabilityResponse> overFiveHours = searchAvailable(9, 0, 14, 30, 1);

        // then
        assertThat(fiveHours).hasSize(1);
        assertThat(overFiveHours).isEmpty();
    }

    @ParameterizedTest(name = "{4}")
    @CsvSource({
        "1,  11:00, 10:00, 1, 예약 시간이 올바르지 않습니다.",
        "1,  10:00, 11:00, 0, 대여 수량은 1개 이상이어야 합니다.",
        "-1, 10:00, 11:00, 1, 이미 시작한 시간대입니다.",
        "15, 10:00, 11:00, 1, 예약은 최대 14일 전부터 가능합니다.",
        "1,  08:30, 10:00, 1, 운영시간은 09:00부터 21:00까지입니다.",
        "1,  20:30, 21:30, 1, 운영시간은 09:00부터 21:00까지입니다.",
        "1,  10:15, 11:00, 1, 예약은 30분 단위로 가능합니다.",
    })
    @DisplayName("빈 장비 검색: 검색 조건이 올바르지 않으면 빈 회의실 검색과 같은 400 오류가 발생한다")
    void availableInvalid(int days, LocalTime start, LocalTime end, int quantity, String message) {
        // given
        LocalDate date = LocalDate.now().plusDays(days);

        // when
        Throwable thrown =
                catchThrowable(() ->
                        equipmentService.getAvailableEquipment(
                                date.atTime(start), date.atTime(end), quantity));

        // then
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        e -> {
                            assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                            assertThat(e.getReason()).isEqualTo(message);
                        });
    }

    /** 내일 날짜의 시각 */
    private static LocalDateTime time(int hour, int minute) {
        return LocalDate.now().plusDays(1).atTime(hour, minute);
    }

    private List<EquipmentAvailabilityResponse> searchAvailable(
            int startHour, int startMinute, int endHour, int endMinute, int quantity) {
        em.flush();
        em.clear();
        return equipmentService.getAvailableEquipment(
                time(startHour, startMinute), time(endHour, endMinute), quantity);
    }

    /** 회의실 예약을 만들고 장비를 빌린다. 예약 상태는 status로 맞춘다. */
    private void rent(
            Equipment equipment,
            int quantity,
            LocalDateTime startAt,
            LocalDateTime endAt,
            ReservationStatus status) {
        String unique = java.util.UUID.randomUUID().toString().substring(0, 8);
        Member member =
                em.persist(
                        new Member(
                                "m" + unique,
                                "password",
                                "회원",
                                unique + "@example.com",
                                "01012345678"));
        Room room =
                em.persist(
                        new Room(
                                "회의실" + unique,
                                1,
                                RoomType.MEETING_ROOM,
                                6,
                                1000L,
                                List.of(),
                                null));
        Reservation reservation =
                new Reservation(member, room, null, 1, startAt, endAt, MemberGrade.BASIC, 10000L);
        LocalDateTime now = LocalDateTime.now();
        if (status == ReservationStatus.CONFIRMED) {
            reservation.confirm(now);
        } else if (status == ReservationStatus.CANCELLED) {
            reservation.cancel(now);
        }
        em.persist(reservation);
        em.persist(new ReservationEquipment(reservation, equipment, quantity));
    }

    private EquipmentCreateRequest createRequest(String name, String price, int quantity) {
        return new EquipmentCreateRequest(name, Long.parseLong(price), quantity);
    }

    /** 요금 1000, 수량 3인 장비를 저장한다. */
    private Long givenEquipment(String name) {
        return em.persistAndGetId(new Equipment(name, 1000L, 3), Long.class);
    }

    private Long givenDeletedEquipment(String name) {
        Equipment equipment = new Equipment(name, 1000L, 3);
        equipment.deactivate();
        return em.persistAndGetId(equipment, Long.class);
    }

    /** 영속성 컨텍스트를 비우고 DB에 저장된 값을 다시 읽는다. */
    private Equipment reload(Long id) {
        em.flush();
        em.clear();
        return em.find(Equipment.class, id);
    }

    private void assertErrorCode(Throwable thrown, ErrorCode errorCode) {
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(errorCode));
    }
}
