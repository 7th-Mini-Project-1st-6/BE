package mini_project_group6.office_space_reservation.ai.controller;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * 현재 요청의 회원 ID를 추출하는 추상화 계층. - 백엔드 Auth(JWT) 통합 전: 개발용 X-User-Id 헤더 사용 - Auth 통합 후: Authentication
 * Principal에서 memberId를 꺼내도록 이 클래스 1곳만 교체하면 됩니다.
 */
@Component
public class CurrentUserResolver {

    public Long resolveUserId(Authentication authentication, Long headerUserId) {
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getName() != null) {
            try {
                return Long.parseLong(authentication.getName());
            } catch (NumberFormatException ignored) {
                // username 문자열 기반 Principal인 경우 개발용 헤더로 폴백
            }
        }
        return (headerUserId != null && headerUserId > 0) ? headerUserId : 1L;
    }
}
