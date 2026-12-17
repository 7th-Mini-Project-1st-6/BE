package mini_project_group6.office_space_reservation.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class FindIdRequest {

    @NotBlank(message = "이메일을 입력해 주세요.")
    @Email(message = "이메일 형식이 올바르지 않습니다.")
    private String email;

    @NotBlank(message = "전화번호를 입력해 주세요.")
    @Pattern(
            regexp = "01[016789]-?\\d{3,4}-?\\d{4}",
            message = "전화번호는 010-1234-5678 또는 01012345678 형식이어야 합니다.")
    private String phone;
}
