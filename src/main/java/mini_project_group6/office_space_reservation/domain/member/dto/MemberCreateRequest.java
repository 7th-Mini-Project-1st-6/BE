package mini_project_group6.office_space_reservation.domain.member.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class MemberCreateRequest {

    @NotBlank(message = "로그인 ID를 입력해 주세요.")
    @Size(max = 50, message = "로그인 ID는 50자 이하여야 합니다.")
    private String username;

    @NotBlank(message = "비밀번호를 입력해 주세요.")
    @Size(min = 8, message = "비밀번호는 8자 이상이어야 합니다.")
    @MaxBytes(value = 72, message = "비밀번호는 72바이트(영문 72자, 한글 24자) 이하여야 합니다.")
    private String password;

    @NotBlank(message = "비밀번호 확인을 입력해 주세요.")
    private String confirmPassword;

    @NotBlank(message = "이름을 입력해 주세요.")
    @Size(max = 100, message = "이름은 100자 이하여야 합니다.")
    private String name;

    @NotBlank(message = "이메일을 입력해 주세요.")
    @Email(message = "이메일 형식이 올바르지 않습니다.")
    @Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
    private String email;

    @NotBlank(message = "전화번호를 입력해 주세요.")
    @Pattern(
            regexp = "01[016789]-?\\d{3,4}-?\\d{4}",
            message = "전화번호는 010-1234-5678 또는 01012345678 형식이어야 합니다.")
    private String phone;

    @AssertTrue(message = "비밀번호가 일치하지 않습니다.")
    public boolean isPasswordConfirmed() {
        if (confirmPassword == null || confirmPassword.isBlank()) {
            return true;
        }

        return password != null && password.equals(confirmPassword);
    }
}
