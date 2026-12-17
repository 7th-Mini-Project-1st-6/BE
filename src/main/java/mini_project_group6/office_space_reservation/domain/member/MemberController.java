package mini_project_group6.office_space_reservation.domain.member;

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

@RestController
@RequestMapping("/api/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    // 내 정보 조회
    @GetMapping("/me")
    public MemberResponse getMyInfo(@AuthenticationPrincipal CustomUserDetails userDetails) {

        Member member = memberService.getMyInfo(userDetails.getMemberId());

        return MemberResponse.from(member);
    }

    // 내 프로필 수정
    @PatchMapping("/me")
    @ResponseStatus(HttpStatus.OK)
    public MemberResponse updateMyInfo(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @Valid @RequestBody MemberUpdateRequest request) {

        Member member = memberService.updateMyInfo(userDetails.getMemberId(), request);

        return MemberResponse.from(member);
    }

    // 내 등급 변경
    @PatchMapping("/me/grade")
    public MemberResponse changeMyGrade(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @Valid @RequestBody MemberGradeUpdateRequest request) {

        Member member = memberService.changeMyGrade(userDetails.getMemberId(), request.getGrade());

        return MemberResponse.from(member);
    }
}
