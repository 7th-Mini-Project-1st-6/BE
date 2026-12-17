package mini_project_group6.office_space_reservation.domain.equipment.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 빈 장비 검색 결과. 검색한 시간에 빌릴 수 있는 수량을 함께 담는다. */
@Getter
@AllArgsConstructor
public class EquipmentAvailabilityResponse {

    private Long id;
    private String name;
    private Long pricePer30min;
    private Integer totalQuantity;
    private Integer availableQuantity; // 검색한 시간 동안 빌릴 수 있는 수량
}
