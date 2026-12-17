package mini_project_group6.office_space_reservation.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 초경량 개발/벤치마크(lite) 프로필 전용 Security 설정. 백엔드 Auth(JWT) 모듈 통합 전까지 AI API를 로컬에서 바로 호출할 수 있도록 허용합니다.
 */
@Configuration
@Profile("lite")
public class LiteSecurityConfig {

    @Bean
    public SecurityFilterChain liteSecurityFilterChain(HttpSecurity http) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth ->
                        auth.requestMatchers("/api/v1/ai/**", "/api/v1/admin/ai/**")
                                .permitAll()
                                .anyRequest()
                                .authenticated())
                .build();
    }
}
