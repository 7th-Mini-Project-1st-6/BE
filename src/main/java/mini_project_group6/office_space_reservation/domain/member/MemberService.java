package mini_project_group6.office_space_reservation.domain.member;

import java.util.Locale;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberCreateRequest;
import mini_project_group6.office_space_reservation.exception.BusinessException;
import mini_project_group6.office_space_reservation.exception.ErrorCode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class MemberService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    public MemberService(MemberRepository memberRepository, PasswordEncoder passwordEncoder) {
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
    }

    // 회원가입
    @Transactional
    public Member register(MemberCreateRequest request) {

        // 로그인 ID 중복 확인
        if (memberRepository.existsByUsername(request.getUsername())) {
            throw new BusinessException(ErrorCode.DUPLICATE_USERNAME);
        }

        // 이메일 중복 확인 (대소문자를 구분하지 않도록 소문자로 저장)
        String email = normalizeEmail(request.getEmail());
        if (memberRepository.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }

        // 비밀번호 암호화
        String encodedPassword = passwordEncoder.encode(request.getPassword());

        // 회원 생성 (BASIC 등급 자동 설정)
        Member member =
                new Member(
                        request.getUsername(),
                        encodedPassword,
                        request.getName(),
                        email,
                        normalizePhone(request.getPhone()));

        try {
            return memberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException e) {
            // 중복 확인 직후 다른 요청이 같은 값으로 먼저 가입한 경우
            throw new BusinessException(
                    isEmailConflict(e) ? ErrorCode.DUPLICATE_EMAIL : ErrorCode.DUPLICATE_USERNAME);
        }
    }

    // 회원 ID로 조회
    public Member findById(Long memberId) {
        return memberRepository
                .findById(memberId)
                .orElseThrow(() -> new IllegalArgumentException("회원을 찾을 수 없습니다."));
    }

    // 로그인 ID로 조회
    public Member findByUsername(String username) {
        return memberRepository
                .findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("회원을 찾을 수 없습니다."));
    }

    // 로그인 ID 중복 확인
    public boolean existsByUsername(String username) {
        return memberRepository.existsByUsername(username);
    }

    // 대소문자를 구분하지 않도록 소문자로 바꾼다.
    private static String normalizeEmail(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    private static String normalizePhone(String phone) {
        return phone.replace("-", "");
    }

    private static boolean isEmailConflict(DataIntegrityViolationException e) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null
                && message.toLowerCase(Locale.ROOT).contains(Member.EMAIL_UNIQUE_KEY);
    }
}
