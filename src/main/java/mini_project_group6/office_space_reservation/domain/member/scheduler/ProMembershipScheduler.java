package mini_project_group6.office_space_reservation.domain.member.scheduler;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mini_project_group6.office_space_reservation.domain.member.MemberGrade;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.member.MemberService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ProMembershipScheduler {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final MemberRepository memberRepository;
    private final MemberService memberService;

    // Pro 이용 기간 만료 회원의 Basic 자동 전환
    @Scheduled(fixedDelay = 60000)
    public void processProExpirations() {

        LocalDateTime now = LocalDateTime.now(KST);

        List<Long> memberIds = memberRepository.findExpiredProMemberIds(MemberGrade.PRO, now);

        for (Long memberId : memberIds) {

            try {
                memberService.processProExpiration(memberId, now);

            } catch (Exception e) {
                log.error("Pro 이용 기간 만료 처리 실패: {}", memberId, e);
            }
        }
    }
}
