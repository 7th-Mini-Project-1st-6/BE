package mini_project_group6.office_space_reservation.domain.reservation.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.member.MemberGrade;

@Getter
@AllArgsConstructor
public class ReservationResponse {

    private Long id;
    private Long memberId;
    private Long roomId;
    private String roomName;
    private RoomType roomType;
    private String title;
    private Integer attendeeCount;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private ReservationStatus status;
    private MemberGrade planAtBooking;
    private BigDecimal totalAmount;
    private LocalDateTime confirmedAt;
    private LocalDateTime checkedInAt;
    private LocalDateTime cancelledAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private List<ReservationEquipmentResponse> equipments;
}
