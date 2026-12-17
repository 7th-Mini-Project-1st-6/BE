package mini_project_group6.office_space_reservation.domain.member;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.auth.CustomUserDetails;
import mini_project_group6.office_space_reservation.domain.member.dto.MyInfoResponse;
import mini_project_group6.office_space_reservation.exception.BusinessException;
import mini_project_group6.office_space_reservation.exception.ErrorCode;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "회원")
@RestController
@RequestMapping("/api/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @Operation(summary = "내 정보 조회", description = "로그인한 회원의 정보와 예약 이용 정지 여부를 조회한다.")
    @GetMapping("/me")
    public MyInfoResponse getMyInfo(@AuthenticationPrincipal CustomUserDetails user) {
        // 토큰 없이 호출하면 null이다.
        if (user == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return memberService.getMyInfo(user.getMemberId());
    }
}
