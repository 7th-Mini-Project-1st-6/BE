package mini_project_group6.office_space_reservation.domain.member.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MemberCreateRequest(
        @NotBlank(message = "로그인 ID를 입력해 주세요.") @Size(max = 50, message = "로그인 ID는 50자 이하여야 합니다.")
                String username,
        @NotBlank(message = "비밀번호를 입력해 주세요.")
                @Size(min = 8, max = 100, message = "비밀번호는 8자 이상 100자 이하여야 합니다.")
                String password) {}
