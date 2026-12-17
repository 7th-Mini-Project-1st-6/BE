package mini_project_group6.office_space_reservation.domain.member.dto;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.member.MemberRole;

@Getter
@AllArgsConstructor
public class MyInfoResponse {

    private Long id;
    private String username;
    private String name;
    private String email;
    private String phone;
    private MemberGrade grade;
    private MemberRole role;
    private int noShowCount;
    private LocalDateTime suspendedUntil;
    private boolean suspended; // 지금 예약 이용 정지 기간인지 여부

    public static MyInfoResponse from(Member member, LocalDateTime now) {
        return new MyInfoResponse(
                member.getMemberId(),
                member.getUsername(),
                member.getName(),
                member.getEmail(),
                member.getPhone(),
                member.getGrade(),
                member.getRole(),
                member.getNoShowCount(),
                member.getSuspendedUntil(),
                member.isSuspended(now));
    }
}
