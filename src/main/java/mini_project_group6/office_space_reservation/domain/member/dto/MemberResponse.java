package mini_project_group6.office_space_reservation.domain.member.dto;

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
    private MemberGrade grade;
    private MemberRole role;

    public static MemberResponse from(Member member) {
        return new MemberResponse(
                member.getMemberId(),
                member.getUsername(),
                member.getName(),
                member.getEmail(),
                member.getGrade(),
                member.getRole());
    }
}
