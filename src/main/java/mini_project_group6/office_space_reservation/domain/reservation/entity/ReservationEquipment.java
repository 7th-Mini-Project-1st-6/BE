package mini_project_group6.office_space_reservation.domain.reservation.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;

@Entity
@Table(
        name = "reservation_equipment",
        indexes = {@Index(name = "idx_resv_equipment_equipment", columnList = "equipment_id")},
        check = {
            @CheckConstraint(name = "ck_resv_equipment_quantity", constraint = "quantity > 0"),
            @CheckConstraint(
                    name = "ck_resv_equipment_price",
                    constraint = "unit_price_per_30min >= 0")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReservationEquipment {

    @EmbeddedId private ReservationEquipmentId id;

    // 예약
    @MapsId("reservationId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "reservation_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_resv_equip_reservation"))
    private Reservation reservation;

    // 대여 장비
    @MapsId("equipmentId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "equipment_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_resv_equip_equipment"))
    private Equipment equipment;

    // 대여 수량
    @Column(nullable = false)
    private Integer quantity;

    // 예약 신청 당시 장비 단가
    @Column(name = "unit_price_per_30min", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPricePer30min;

    public ReservationEquipment(Reservation reservation, Equipment equipment, Integer quantity) {

        this.id = new ReservationEquipmentId(reservation.getId(), equipment.getId());
        this.reservation = reservation;
        this.equipment = equipment;
        this.quantity = quantity;
        this.unitPricePer30min = equipment.getPricePer30min();
    }

    // 장비 대여 수량 변경
    public void updateQuantity(Integer quantity) {

        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException("장비 대여 수량은 양수여야 합니다.");
        }

        this.quantity = quantity;
    }
}
