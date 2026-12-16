package mini_project_group6.office_space_reservation.auth;

import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.member.MemberRole;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** 회원가입으로는 관리자를 만들 수 없으므로 앱을 시작할 때 설정값으로 관리자 계정을 만든다. 이미 있으면 바꾸지 않는다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminAccountInitializer implements ApplicationRunner {

    private final AuthProperties properties;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        AuthProperties.Admin admin = properties.admin();
        if (admin == null) {
            return;
        }
        validate(admin);

        memberRepository
                .findByUsername(admin.username())
                .ifPresentOrElse(
                        existing -> {
                            if (existing.getRole() != MemberRole.ADMIN) {
                                log.warn("관리자 계정을 만들지 못했습니다. 같은 로그인 ID를 쓰는 일반 회원이 있습니다.");
                            }
                        },
                        () ->
                                memberRepository.save(
                                        Member.createAdmin(
                                                admin.username(),
                                                passwordEncoder.encode(admin.password()))));
    }

    private static void validate(AuthProperties.Admin admin) {
        if (admin.username() == null || admin.username().isBlank()) {
            throw new IllegalStateException("관리자 로그인 ID(app.auth.admin.username)를 설정해 주세요.");
        }
        String password = admin.password();
        if (password == null
                || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException(
                    "관리자 비밀번호(app.auth.admin.password)는 8자 이상, 72바이트 이하여야 합니다.");
        }
    }
}
