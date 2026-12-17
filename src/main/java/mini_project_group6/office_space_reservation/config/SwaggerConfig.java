package mini_project_group6.office_space_reservation.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;

@Configuration
public class SwaggerConfig {

    private static final String BEARER = "bearerAuth";

    @Bean
    public OpenAPI openAPI() {
        // Authorize 버튼에 로그인으로 받은 accessToken을 넣으면 모든 요청에 함께 보낸다.
        SecurityScheme bearer =
                new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT");
        return new OpenAPI()
                .info(new Info().title("공유오피스 예약 API").version("v1"))
                .components(new Components().addSecuritySchemes(BEARER, bearer))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }

    // Swagger 화면과 API 문서는 로그인 없이 볼 수 있게 한다. 다른 API의 인증에는 영향을 주지 않는다.
    @Bean
    public WebSecurityCustomizer swaggerSecurityCustomizer() {
        return web ->
                web.ignoring()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**");
    }
}
