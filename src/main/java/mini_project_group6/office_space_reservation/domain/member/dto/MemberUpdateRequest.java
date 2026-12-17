package mini_project_group6.office_space_reservation.domain.member.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class MemberUpdateRequest {

    @Size(max = 50, message = "닉네임은 50자 이하여야 합니다.")
    @Pattern(regexp = ".*\\S.*", message = "닉네임은 공백만 입력할 수 없습니다.")
    private String nickname;

    @Size(max = 500, message = "프로필 이미지 URL은 500자 이하여야 합니다.")
    @Pattern(regexp = "(?i)^https?://.+$", message = "올바른 프로필 이미지 URL을 입력해 주세요.")
    private String profileImageUrl;
}
