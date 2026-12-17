package mini_project_group6.office_space_reservation.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.auth.dto.FindIdRequest;
import mini_project_group6.office_space_reservation.auth.dto.FindIdResponse;
import mini_project_group6.office_space_reservation.auth.dto.LoginRequest;
import mini_project_group6.office_space_reservation.auth.dto.LoginResponse;
import mini_project_group6.office_space_reservation.auth.dto.ResetPasswordRequest;
import mini_project_group6.office_space_reservation.domain.member.MemberService;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberCreateRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "인증", description = "회원가입, 로그인, 계정 찾기 API")
@SecurityRequirements // Swagger에서 토큰이 필요 없는 API로 표시한다.
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final MemberService memberService;
    private final AuthService authService;

    @Operation(summary = "회원가입", description = "일반 회원으로 가입하고 accessToken을 발급한다.")
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse signup(@Valid @RequestBody MemberCreateRequest request) {
        return authService.signup(request);
    }

    @Operation(summary = "로그인", description = "accessToken을 발급한다. 다른 API는 이 토큰이 있어야 호출할 수 있다.")
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @Operation(summary = "아이디 찾기", description = "이메일과 전화번호가 모두 일치하면 아이디를 일부 가려서 알려 준다.")
    @PostMapping("/find-id")
    public FindIdResponse findId(@Valid @RequestBody FindIdRequest request) {
        return new FindIdResponse(
                memberService.findMaskedUsername(request.getEmail(), request.getPhone()));
    }

    @Operation(
            summary = "비밀번호 재설정",
            description = "이메일과 전화번호가 모두 일치하면 새 비밀번호로 바꾼다. 기존 토큰은 쓸 수 없게 된다.")
    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        memberService.resetPassword(
                request.getEmail(), request.getPhone(), request.getNewPassword());
    }
}
