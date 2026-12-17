package mini_project_group6.office_space_reservation.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import java.time.Duration;
import java.util.Optional;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.member.MemberRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminAccountInitializerTest {

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Test
    @DisplayName("관리자 계정이 없으면 비밀번호를 암호화해 만든다")
    void create() {
        // given
        given(memberRepository.findByUsername("admin")).willReturn(Optional.empty());

        // when
        initializer("admin", "admin-password").run(null);

        // then
        ArgumentCaptor<Member> saved = ArgumentCaptor.forClass(Member.class);
        then(memberRepository).should().save(saved.capture());
        assertThat(saved.getValue().getRole()).isEqualTo(MemberRole.ADMIN);
        assertThat(passwordEncoder.matches("admin-password", saved.getValue().getPassword()))
                .isTrue();
    }

    @Test
    @DisplayName("같은 아이디의 일반 회원이 있으면 관리자로 바꾸지 않는다")
    void keepExistingMember() {
        // given
        Member member = new Member("admin", "encoded");
        given(memberRepository.findByUsername("admin")).willReturn(Optional.of(member));

        // when
        initializer("admin", "admin-password").run(null);

        // then
        then(memberRepository).should(never()).save(any());
        assertThat(member.getRole()).isEqualTo(MemberRole.MEMBER);
    }

    @ParameterizedTest(name = "아이디 [{0}], 비밀번호 [{1}]")
    @CsvSource({"'', admin-password", "admin, ''", "admin, short"})
    @DisplayName("관리자 설정이 비어 있거나 비밀번호가 짧으면 앱을 시작하지 않는다")
    void invalid(String username, String password) {
        // given
        AdminAccountInitializer initializer = initializer(username, password);

        // when & then
        assertThatThrownBy(() -> initializer.run(null)).isInstanceOf(IllegalStateException.class);
        then(memberRepository).should(never()).save(any());
    }

    private AdminAccountInitializer initializer(String username, String password) {
        AuthProperties properties =
                new AuthProperties(
                        null, Duration.ofHours(1), new AuthProperties.Admin(username, password));
        return new AdminAccountInitializer(properties, memberRepository, passwordEncoder);
    }
}
