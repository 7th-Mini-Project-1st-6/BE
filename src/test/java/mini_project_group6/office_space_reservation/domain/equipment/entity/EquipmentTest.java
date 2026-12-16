package mini_project_group6.office_space_reservation.domain.equipment.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.math.BigDecimal;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

@DataJpaTest
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE) // application-test.yaml의 H2를 쓴다.
class EquipmentTest {

    @Autowired private TestEntityManager em;

    @Test
    @DisplayName("장비를 저장하면 사용 상태이고 생성일시와 수정일시가 기록된다")
    void save() {
        // given
        Equipment equipment = equipment("빔프로젝터", "1500.50", 3);

        // when
        Long id = em.persistAndFlush(equipment).getId();
        em.clear();

        // then
        Equipment found = em.find(Equipment.class, id);
        assertThat(found.getName()).isEqualTo("빔프로젝터");
        assertThat(found.getPricePer30min()).isEqualByComparingTo("1500.50");
        assertThat(found.getTotalQuantity()).isEqualTo(3);
        assertThat(found.isActive()).isTrue();
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    @DisplayName("요금과 수량은 0이어도 저장된다")
    void saveZero() {
        // given
        Equipment equipment = equipment("Mac 젠더", "0", 0);

        // when
        Equipment saved = em.persistAndFlush(equipment);

        // then
        assertThat(saved.getId()).isNotNull();
    }

    @Test
    @DisplayName("같은 이름의 장비는 저장할 수 없다")
    void duplicateName() {
        // given
        em.persistAndFlush(equipment("빔프로젝터", "1000", 1));
        Equipment duplicate = equipment("빔프로젝터", "2000", 2);

        // when
        Throwable thrown = catchThrowable(() -> em.persistAndFlush(duplicate));

        // then
        assertViolated(thrown, "uq_equipment_name");
    }

    @Test
    @DisplayName("요금이 음수인 장비는 저장할 수 없다")
    void negativePrice() {
        // given
        Equipment equipment = equipment("빔프로젝터", "-1", 1);

        // when
        Throwable thrown = catchThrowable(() -> em.persistAndFlush(equipment));

        // then
        assertViolated(thrown, "ck_equipment_price");
    }

    @Test
    @DisplayName("수량이 음수인 장비는 저장할 수 없다")
    void negativeQuantity() {
        // given
        Equipment equipment = equipment("빔프로젝터", "1000", -1);

        // when
        Throwable thrown = catchThrowable(() -> em.persistAndFlush(equipment));

        // then
        assertViolated(thrown, "ck_equipment_quantity");
    }

    private Equipment equipment(String name, String price, int quantity) {
        return new Equipment(name, new BigDecimal(price), quantity);
    }

    private void assertViolated(Throwable thrown, String constraintName) {
        assertThat(thrown)
                .isInstanceOf(ConstraintViolationException.class)
                .message()
                .containsIgnoringCase(constraintName);
    }
}
