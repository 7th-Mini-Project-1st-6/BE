package mini_project_group6.office_space_reservation.domain.member.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class MemberGradeUpdateRequest {

    @NotNull(message = "변경할 등급을 입력해 주세요.")
    private MemberGrade grade;
}
