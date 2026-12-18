package mini_project_group6.office_space_reservation.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import mini_project_group6.office_space_reservation.auth.AuthProperties;
import mini_project_group6.office_space_reservation.auth.CustomUserDetails;
import mini_project_group6.office_space_reservation.auth.CustomUserDetailsService;
import mini_project_group6.office_space_reservation.auth.TokenProvider;
import mini_project_group6.office_space_reservation.exception.ErrorCode;
import mini_project_group6.office_space_reservation.exception.ErrorResponse;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

    private static final int MIN_SECRET_BYTES = 32;

    // lite 프로필은 AI 개발용 보안 설정(LiteSecurityConfig)을 따로 쓴다.
    @Bean
    @Profile("!lite")
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http, JsonMapper jsonMapper, CustomUserDetailsService userDetailsService)
            throws Exception {
        // 401: 로그인하지 않았거나 토큰이 올바르지 않을 때의 응답
        AuthenticationEntryPoint unauthorized =
                (request, response, e) -> write(response, jsonMapper, ErrorCode.UNAUTHORIZED);
        // 403: 로그인은 했지만 권한이 없을 때의 응답
        AccessDeniedHandler forbidden =
                (request, response, e) -> write(response, jsonMapper, ErrorCode.FORBIDDEN);

        return http
                // CORS: 허용한 프론트 주소에서 온 브라우저 요청만 받는다.
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                // CSRF 방어: 브라우저가 자동으로 보내는 쿠키를 쓰지 않고 토큰을 헤더로 받으므로 끈다.
                .csrf(AbstractHttpConfigurer::disable)
                // 기본 로그아웃(/logout): 세션을 지우는 기능이라 세션이 없는 JWT 방식에서는 끈다.
                .logout(AbstractHttpConfigurer::disable)
                // 세션: 서버에 로그인 상태를 저장하지 않고 요청마다 토큰으로 확인한다.
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // 접근 권한: 위에서부터 차례로 확인해 처음 맞는 규칙을 적용하므로 순서가 중요하다.
                .authorizeHttpRequests(auth ->
                        auth
                                // 서버 내부의 에러 처리 요청: 막으면 원래 에러 대신 401이 나갈 수 있어 허용한다.
                                .dispatcherTypeMatchers(DispatcherType.ERROR)
                                .permitAll()
                                // Swagger 화면과 API 문서: 누구나
                                .requestMatchers(
                                        HttpMethod.GET,
                                        "/swagger-ui.html",
                                        "/swagger-ui/**",
                                        "/v3/api-docs/**")
                                .permitAll()
                                // 회원가입, 로그인, 아이디 찾기, 비밀번호 재설정: 누구나
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/auth/signup",
                                        "/api/auth/login",
                                        "/api/auth/find-id",
                                        "/api/auth/reset-password")
                                .permitAll()
                                // 회의실, 장비 조회(빈 회의실 검색 포함): 누구나
                                .requestMatchers(
                                        HttpMethod.GET, "/api/rooms/**", "/api/equipment/**")
                                .permitAll()
                                // AI 채팅 및 대화 초기화: 비로그인 게스트도 정책·빈 공간 문의 허용 (개인 조회·예약·취소는 Tool 내부에서
                                // 차단)
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/ai/chat",
                                        "/api/v1/ai/chat/stream")
                                .permitAll()
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/ai/conversations/**")
                                .permitAll()
                                // 회의실, 장비의 등록·수정·삭제(조회는 위에서 허용)와 관리자 API: 관리자
                                .requestMatchers(
                                        "/api/rooms/**",
                                        "/api/equipment/**",
                                        "/api/admin/**",
                                        "/api/v1/admin/**")
                                .hasRole("ADMIN")
                                // 그 외 모든 요청(예약, 결제, 내 정보, AI 채팅 등): 로그인한 회원
                                .anyRequest()
                                .authenticated())
                // JWT 인증: Authorization 헤더의 토큰을 검증하고, 토큰의 로그인 ID로 회원을 조회한다.
                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(jwt ->
                                        jwt.jwtAuthenticationConverter(
                                                memberConverter(userDetailsService)))
                                // 토큰이 잘못되었거나 만료되었을 때의 응답
                                .authenticationEntryPoint(unauthorized)
                                .accessDeniedHandler(forbidden))
                // 예외 응답: 토큰 없이 요청하거나 권한이 없을 때 공통 에러 형식으로 응답한다.
                .exceptionHandling(e ->
                        e.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .build();
    }

    // 브라우저에서 API를 호출할 수 있는 프론트 주소. 주소가 늘어나면 여기에 추가한다.
    @Bean
    public UrlBasedCorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of("http://localhost:3000", "http://127.0.0.1:3000"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // 로그인할 때 아이디와 비밀번호를 확인한다.
    @Bean
    public AuthenticationManager authenticationManager(
            UserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    @Bean
    public SecretKey jwtSecretKey(AuthProperties properties) {
        return new SecretKeySpec(secretBytes(properties.jwtSecret()), "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtSecretKey) {
        return NimbusJwtDecoder.withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
    }

    // 키를 설정하지 않은 개발 환경에서는 임시 키를 만든다. 앱을 다시 시작하면 이전 토큰은 쓸 수 없다.
    private static byte[] secretBytes(String secret) {
        if (secret == null) {
            byte[] random = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(random);
            return random;
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT 서명 키(app.auth.jwt-secret)는 32바이트 이상이어야 합니다.");
        }
        return bytes;
    }

    // 토큰의 로그인 ID로 회원을 다시 조회해 탈퇴, 역할 변경, 비밀번호 변경을 바로 반영한다.
    private static Converter<Jwt, AbstractAuthenticationToken> memberConverter(
            CustomUserDetailsService userDetailsService) {
        return jwt -> {
            CustomUserDetails user = userDetailsService.loadUserByUsername(jwt.getSubject());
            if (!user.isEnabled()) {
                throw new DisabledException("탈퇴한 회원입니다.");
            }
            // 비밀번호를 바꾸기 전에 발급한 토큰은 버전이 다르다.
            if (!(jwt.getClaim(TokenProvider.VERSION_CLAIM) instanceof Number version)
                    || version.longValue() != user.getTokenVersion()) {
                throw new CredentialsExpiredException("더 이상 쓸 수 없는 토큰입니다.");
            }
            return UsernamePasswordAuthenticationToken.authenticated(
                    user, null, user.getAuthorities());
        };
    }

    private static void write(HttpServletResponse response, JsonMapper jsonMapper, ErrorCode code)
            throws IOException {
        response.setStatus(code.getStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(jsonMapper.writeValueAsString(ErrorResponse.of(code)));
    }
}
