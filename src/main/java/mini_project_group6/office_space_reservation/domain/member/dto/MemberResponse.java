package mini_project_group6.office_space_reservation.domain.member.dto;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Getter;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.member.MemberRole;

@Getter
@AllArgsConstructor
public class MemberResponse {

    private Long id;
    private String username;
    private String name;
    private String email;
    private String phone;
    private String nickname;
    private String profileImageUrl;
    private MemberGrade grade;
    private MemberRole role;
    private int noShowCount;
    private LocalDateTime suspendedUntil;

    public static MemberResponse from(Member member) {
        return new MemberResponse(
                member.getMemberId(),
                member.getUsername(),
                member.getName(),
                member.getEmail(),
                member.getPhone(),
                member.getNickname(),
                member.getProfileImageUrl(),
                member.getGrade(),
                member.getRole(),
                member.getNoShowCount(),
                member.getSuspendedUntil());
    }
}
