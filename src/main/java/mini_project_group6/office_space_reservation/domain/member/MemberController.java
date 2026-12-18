package mini_project_group6.office_space_reservation.domain.member;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.auth.CustomUserDetails;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberGradeUpdateRequest;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberResponse;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberUpdateRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "회원")
@RestController
@RequestMapping("/api/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @Operation(summary = "내 정보 조회")
    @GetMapping("/me")
    public MemberResponse getMyInfo(@AuthenticationPrincipal CustomUserDetails userDetails) {

        Member member = memberService.getMyInfo(userDetails.getMemberId());

        return MemberResponse.from(member);
    }

    @Operation(summary = "내 프로필 수정", description = "닉네임과 프로필 이미지 URL 중 보낸 값만 수정합니다.")
    @PatchMapping("/me")
    @ResponseStatus(HttpStatus.OK)
    public MemberResponse updateMyInfo(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @Valid @RequestBody MemberUpdateRequest request) {

        Member member = memberService.updateMyInfo(userDetails.getMemberId(), request);

        return MemberResponse.from(member);
    }

    // 회원 등급 전환 및 Pro 이용권 구매
    @Operation(
            summary = "내 등급 변경",
            description =
                    "Pro 전환 시 99,000크레딧이 차감되며, "
                            + "전환일을 포함하여 30일간 이용할 수 있습니다. "
                            + "Basic 전환 요청 시에도 기존 Pro 종료일까지 혜택이 유지됩니다.")
    @PatchMapping("/me/grade")
    public MemberResponse changeMyGrade(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @Valid @RequestBody MemberGradeUpdateRequest request) {

        Member member = memberService.changeMyGrade(userDetails.getMemberId(), request.getGrade());

        return MemberResponse.from(member);
    }
}
