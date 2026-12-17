package mini_project_group6.office_space_reservation.domain.member;

import java.util.Locale;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberCreateRequest;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberUpdateRequest;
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

        // 이메일 중복 확인
        String email = normalizeEmail(request.getEmail());
        if (memberRepository.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }

        // 비밀번호 암호화
        String encodedPassword = passwordEncoder.encode(request.getPassword());

        // 회원 생성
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
            throw new BusinessException(
                    isEmailConflict(e) ? ErrorCode.DUPLICATE_EMAIL : ErrorCode.DUPLICATE_USERNAME);
        }
    }

    // 아이디 찾기
    public String findMaskedUsername(String email, String phone) {
        return memberRepository
                .findByEmail(normalizeEmail(email))
                .filter(member -> isActiveWithPhone(member, phone))
                .map(member -> mask(member.getUsername()))
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
    }

    // 비밀번호 재설정
    @Transactional
    public void resetPassword(String email, String phone, String newPassword) {

        String encodedPassword = passwordEncoder.encode(newPassword);

        memberRepository
                .findByEmailForUpdate(normalizeEmail(email))
                .filter(member -> isActiveWithPhone(member, phone))
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND))
                .changePassword(encodedPassword);
    }

    // 내 정보 조회
    public Member getMyInfo(Long memberId) {
        return findById(memberId);
    }

    // 내 프로필 수정
    @Transactional
    public Member updateMyInfo(Long memberId, MemberUpdateRequest request) {

        Member member = findById(memberId);

        member.updateProfile(request.getNickname(), request.getProfileImageUrl());

        return member;
    }

    // 내 등급 변경
    @Transactional
    public Member changeMyGrade(Long memberId, MemberGrade grade) {

        Member member = findById(memberId);

        member.changeGrade(grade);

        return member;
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

    // 탈퇴하지 않았고 전화번호가 일치하는지 확인
    private static boolean isActiveWithPhone(Member member, String phone) {
        return member.getStatus() == MemberStatus.ACTIVE
                && normalizePhone(phone).equals(member.getPhone());
    }

    // 이메일 소문자 변환
    private static String normalizeEmail(String email) {
        return email.toLowerCase(Locale.ROOT);
    }

    // 전화번호 하이픈 제거
    private static String normalizePhone(String phone) {
        return phone.replace("-", "");
    }

    // 아이디 일부 마스킹
    private static String mask(String username) {
        int visible = Math.min(2, username.length() / 2);
        return username.substring(0, visible) + "*".repeat(username.length() - visible);
    }

    // 이메일 중복 오류 확인
    private static boolean isEmailConflict(DataIntegrityViolationException e) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null
                && message.toLowerCase(Locale.ROOT).contains(Member.EMAIL_UNIQUE_KEY);
    }
}
