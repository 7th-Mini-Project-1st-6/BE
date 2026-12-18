package mini_project_group6.office_space_reservation.domain.member;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;
import mini_project_group6.office_space_reservation.domain.credit.service.CreditService;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberCreateRequest;
import mini_project_group6.office_space_reservation.domain.member.dto.MemberUpdateRequest;
import mini_project_group6.office_space_reservation.exception.BusinessException;
import mini_project_group6.office_space_reservation.exception.ErrorCode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class MemberService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    // 운영정책 기준 시간대
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final CreditService creditService;

    // 회원 서비스 의존성 초기화
    public MemberService(
            MemberRepository memberRepository,
            PasswordEncoder passwordEncoder,
            CreditService creditService) {

        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
        this.creditService = creditService;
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
        member.updateProfile(request.getNickname(), null);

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

    // 내 정보 조회 및 Pro 만료 상태 반영
    @Transactional
    public Member getMyInfo(Long memberId) {

        Member member = findMemberForUpdate(memberId);

        member.expireProIfNeeded(LocalDateTime.now(KST));

        return member;
    }

    // 내 프로필 수정
    @Transactional
    public Member updateMyInfo(Long memberId, MemberUpdateRequest request) {

        Member member = findById(memberId);

        member.updateProfile(request.getNickname(), request.getProfileImageUrl());

        return member;
    }

    // Pro 전환 및 이용 기간에 따른 회원 등급 관리
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Member changeMyGrade(Long memberId, MemberGrade grade) {

        Member member = findMemberForUpdate(memberId);

        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "활성화된 회원만 등급을 변경할 수 있습니다.");
        }

        if (grade == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "변경할 등급을 입력해 주세요.");
        }

        LocalDateTime now = LocalDateTime.now(KST);

        // 기존 Pro 이용 기간 만료 여부 확인
        member.expireProIfNeeded(now);

        // Basic 전환 요청 시 기존 Pro 종료일까지 혜택 유지
        if (grade == MemberGrade.BASIC) {

            if (!member.isProActive(now)) {
                member.changeGrade(MemberGrade.BASIC);
            }

            return member;
        }

        // Pro 이용 기간 중 중복 가입 방지
        if (member.isProActive(now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 Pro 이용 기간 중입니다.");
        }

        // Pro 이용료 차감 및 거래 원장 저장
        creditService.deductProSubscriptionCredit(member, Member.PRO_SUBSCRIPTION_PRICE);

        // Pro 활성화 및 30일 이용 기간 설정
        member.activatePro(now);

        return member;
    }

    // Pro 이용 기간이 만료된 회원의 Basic 자동 전환
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void processProExpiration(Long memberId, LocalDateTime now) {

        memberRepository
                .findMemberForUpdate(memberId)
                .ifPresent(member -> member.expireProIfNeeded(now));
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

    // 회원 비관적 잠금 및 조회
    private Member findMemberForUpdate(Long memberId) {

        return memberRepository
                .findMemberForUpdate(memberId)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."));
    }
}
