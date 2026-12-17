package mini_project_group6.office_space_reservation.auth;

import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.auth.dto.LoginRequest;
import mini_project_group6.office_space_reservation.auth.dto.LoginResponse;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.member.MemberService;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberCreateRequest;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberResponse;
import mini_project_group6.office_space_reservation.exception.BusinessException;
import mini_project_group6.office_space_reservation.exception.ErrorCode;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final MemberRepository memberRepository;
    private final MemberService memberService;
    private final TokenProvider tokenProvider;

    // 가입하면 바로 로그인한 것으로 처리한다.
    public LoginResponse signup(MemberCreateRequest request) {
        return toLoginResponse(memberService.register(request));
    }

    public LoginResponse login(LoginRequest request) {
        String username = authenticate(request);
        Member member =
                memberRepository
                        .findByUsername(username)
                        .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));

        return toLoginResponse(member);
    }

    private LoginResponse toLoginResponse(Member member) {
        return new LoginResponse(
                tokenProvider.createToken(member.getUsername(), member.getTokenVersion()),
                "Bearer",
                tokenProvider.getValiditySeconds(),
                MemberResponse.from(member));
    }

    // 없는 아이디, 틀린 비밀번호, 탈퇴한 회원을 구분할 수 없도록 같은 에러로 응답한다.
    private String authenticate(LoginRequest request) {
        try {
            return authenticationManager
                    .authenticate(
                            UsernamePasswordAuthenticationToken.unauthenticated(
                                    request.getUsername(), request.getPassword()))
                    .getName();
        } catch (BadCredentialsException | DisabledException e) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
    }
}
