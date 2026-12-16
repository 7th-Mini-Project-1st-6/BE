package mini_project_group6.office_space_reservation.domain.member;

import mini_project_group6.office_space_reservation.domain.member.dto.MemberCreateRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class MemberService {

    private final MemberRepository memberRepository;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public MemberService(MemberRepository memberRepository) {
        this.memberRepository = memberRepository;
    }

    // 회원가입
    @Transactional
    public Member register(MemberCreateRequest request) {

        // 로그인 ID 중복 확인
        if (memberRepository.existsByUsername(request.username())) {
            throw new IllegalArgumentException("이미 사용 중인 로그인 ID입니다.");
        }

        // 비밀번호 암호화
        String encodedPassword = passwordEncoder.encode(request.password());

        // 회원 생성 (BASIC 등급 자동 설정)
        Member member = new Member(request.username(), encodedPassword);

        return memberRepository.save(member);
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
}
