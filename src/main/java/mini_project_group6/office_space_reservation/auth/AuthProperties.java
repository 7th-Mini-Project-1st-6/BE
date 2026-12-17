package mini_project_group6.office_space_reservation.auth;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 로그인 설정.
 *
 * @param jwtSecret 토큰 서명 키. 32바이트 이상이어야 한다. 설정하지 않으면 앱을 시작할 때마다 새로 만든다.
 * @param tokenValidity 토큰 유효 시간
 * @param admin 앱을 시작할 때 만들 관리자 계정. 설정하지 않으면 만들지 않는다.
 */
@ConfigurationProperties("app.auth")
public record AuthProperties(
        String jwtSecret, @DefaultValue("1h") Duration tokenValidity, Admin admin) {

    public record Admin(String username, String password) {}
}
