package mini_project_group6.office_space_reservation.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberResponse;

@Getter
@AllArgsConstructor
public class LoginResponse {

    private String accessToken;
    private String tokenType;
    private long expiresIn; // 토큰의 유효 시간(초)
    private MemberResponse member;
}
