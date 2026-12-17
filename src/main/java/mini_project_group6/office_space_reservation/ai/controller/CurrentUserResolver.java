package mini_project_group6.office_space_reservation.ai.controller;

import mini_project_group6.office_space_reservation.auth.CustomUserDetails;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * 현재 요청의 회원 ID를 추출하는 추상화 계층. - JWT 인증 시: CustomUserDetails Principal에서 memberId를 추출합니다. - 로컬 개발/테스트
 * 환경(미인증): X-User-Id 헤더로 폴백합니다.
 */
@Component
public class CurrentUserResolver {

    public Long resolveUserId(Authentication authentication, Long headerUserId) {
        if (authentication != null && authentication.isAuthenticated()) {
            if (authentication.getPrincipal() instanceof CustomUserDetails userDetails
                    && userDetails.getMemberId() != null) {
                return userDetails.getMemberId();
            }
            if (authentication.getName() != null) {
                try {
                    return Long.parseLong(authentication.getName());
                } catch (NumberFormatException ignored) {
                    // username 문자열 기반 Principal인 경우 개발용 헤더로 폴백
                }
            }
        }
        return (headerUserId != null && headerUserId > 0) ? headerUserId : 1L;
    }
}
