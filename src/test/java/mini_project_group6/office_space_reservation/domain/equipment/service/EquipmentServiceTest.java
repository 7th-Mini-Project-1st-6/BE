package mini_project_group6.office_space_reservation.domain.equipment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.doReturn;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentCreateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentResponse;
import mini_project_group6.office_space_reservation.domain.equipment.dto.EquipmentUpdateRequest;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.exception.BusinessException;
import mini_project_group6.office_space_reservation.exception.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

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
        assertThat(response.getPricePer30min()).isEqualByComparingTo("1000");
        assertThat(response.getTotalQuantity()).isEqualTo(3);
        assertThat(response.getCreatedAt()).isNotNull();
        assertThat(response.getUpdatedAt()).isNotNull();

        Equipment saved = reload(response.getId());
        assertThat(saved.getName()).isEqualTo("빔프로젝터");
        assertThat(saved.getPricePer30min()).isEqualByComparingTo("1000");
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
        assertThat(saved.getPricePer30min()).isEqualByComparingTo("2000");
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
        assertThat(saved.getPricePer30min()).isEqualByComparingTo("1000");
        assertThat(saved.getTotalQuantity()).isEqualTo(7);
    }

    @Test
    @DisplayName("자기 이름을 그대로 보내도 수정할 수 있다")
    void updateWithSameName() {
        // given
        Long id = givenEquipment("빔프로젝터");
        EquipmentUpdateRequest request =
                new EquipmentUpdateRequest("빔프로젝터", new BigDecimal("1500"), null);

        // when
        EquipmentResponse response = equipmentService.updateEquipment(id, request);

        // then
        assertThat(response.getPricePer30min()).isEqualByComparingTo("1500");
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
        assertThat(reload(id).getPricePer30min()).isEqualByComparingTo("1000");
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

    private EquipmentCreateRequest createRequest(String name, String price, int quantity) {
        return new EquipmentCreateRequest(name, new BigDecimal(price), quantity);
    }

    /** 요금 1000, 수량 3인 장비를 저장한다. */
    private Long givenEquipment(String name) {
        return em.persistAndGetId(new Equipment(name, new BigDecimal("1000"), 3), Long.class);
    }

    private Long givenDeletedEquipment(String name) {
        Equipment equipment = new Equipment(name, new BigDecimal("1000"), 3);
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
