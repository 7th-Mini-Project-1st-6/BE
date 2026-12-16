package mini_project_group6.office_space_reservation.domain.reservation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class ReservationEquipmentId implements Serializable {

    @Column(name = "reservation_id")
    private Long reservationId;

    @Column(name = "equipment_id")
    private Long equipmentId;
}
