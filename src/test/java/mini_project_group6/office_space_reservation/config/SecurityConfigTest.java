package mini_project_group6.office_space_reservation.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import mini_project_group6.office_space_reservation.auth.AuthProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SecurityConfigTest {

    private final SecurityConfig config = new SecurityConfig();

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "1234567890123456789012345678901"})
    @DisplayName("JWT 서명 키가 32바이트보다 짧으면 앱을 시작하지 않는다")
    void shortSecret(String secret) {
        // given
        AuthProperties properties = new AuthProperties(secret, Duration.ofHours(1), null);

        // when & then
        assertThatThrownBy(() -> config.jwtSecretKey(properties))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("JWT 서명 키를 설정하지 않으면 매번 다른 임시 키를 만든다")
    void randomSecret() {
        // given
        AuthProperties properties = new AuthProperties(null, Duration.ofHours(1), null);

        // when
        byte[] first = config.jwtSecretKey(properties).getEncoded();
        byte[] second = config.jwtSecretKey(properties).getEncoded();

        // then
        assertThat(first).hasSize(32).isNotEqualTo(second);
    }

    @Test
    @DisplayName("prod에서 환경변수를 빠뜨리면 변수 이름이 값으로 쓰이지 않고 빈 값이 된다")
    void missingEnvironmentVariables() {
        // given
        ApplicationContextRunner runner =
                new ApplicationContextRunner()
                        .withInitializer(new ConfigDataApplicationContextInitializer())
                        .withPropertyValues("spring.profiles.active=prod")
                        .withUserConfiguration(PropertiesOnly.class);

        // when & then
        runner.run(context -> {
            AuthProperties properties = context.getBean(AuthProperties.class);
            assertThat(properties.jwtSecret()).isEmpty();
            assertThat(properties.admin().username()).isEmpty();
            assertThat(properties.admin().password()).isEmpty();
        });
    }

    @EnableConfigurationProperties(AuthProperties.class)
    static class PropertiesOnly {}
}
