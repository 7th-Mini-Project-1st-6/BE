package mini_project_group6.office_space_reservation.domain.member.dto;

import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.AllArgsConstructor;
import lombok.Getter;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.member.MemberRole;

@Getter
@AllArgsConstructor
public class MemberResponse {

    private Long id;
    private String username;
    private String name;
    private String email;
    private String phone;
    private String nickname;
    private String profileImageUrl;
    private MemberGrade grade;
    private MemberRole role;
    private int noShowCount;
    private LocalDateTime suspendedUntil;

    // 현재 보유 크레딧
    private long creditBalance;

    // Pro 이용 시작 및 만료 시각 (KST)
    private LocalDateTime proStartedAt;
    private LocalDateTime proExpiresAt;

    // 현재 Pro 이용 가능 여부
    private boolean proActive;

    // 회원 정보를 응답 DTO로 변환
    public static MemberResponse from(Member member) {

        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));

        return new MemberResponse(
                member.getMemberId(),
                member.getUsername(),
                member.getName(),
                member.getEmail(),
                member.getPhone(),
                member.getNickname(),
                member.getProfileImageUrl(),
                member.getEffectiveGrade(now),
                member.getRole(),
                member.getNoShowCount(),
                member.getSuspendedUntil(),
                member.getCreditBalance(),
                member.getProStartedAt(),
                member.getProExpiresAt(),
                member.isProActive(now));
    }
}
