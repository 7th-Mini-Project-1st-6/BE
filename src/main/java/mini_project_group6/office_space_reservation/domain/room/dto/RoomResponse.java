package mini_project_group6.office_space_reservation.domain.room.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;

@Getter
@AllArgsConstructor
public class RoomResponse {

    private Long id;
    private String name;
    private Integer floor;
    private RoomType roomType;
    private Integer capacity;
    private BigDecimal pricePer30min;
    private List<String> facilities;
    private String description;
    private boolean isActive;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
