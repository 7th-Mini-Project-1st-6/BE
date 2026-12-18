package mini_project_group6.office_space_reservation.domain.reservation.scheduler;

import java.time.LocalDateTime;
import java.util.List;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.entity.ReservationStatus;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationStatusService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReservationScheduler {

    private final ReservationRepository reservationRepository;
    private final ReservationStatusService reservationStatusService;
    private final MemberRepository memberRepository;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    // 자동 노쇼 처리
    @Scheduled(fixedDelay = 60000)
    public void processNoShows() {

        LocalDateTime now = LocalDateTime.now(KST);

        List<Object[]> targets =
                reservationRepository.findNoShowTargets(
                        ReservationStatus.CONFIRMED, now.minusMinutes(15));

        for (Object[] target : targets) {

            Long reservationId = (Long) target[0];
            Long memberId = (Long) target[1];

            try {
                reservationStatusService.processNoShow(reservationId, memberId, now);
            } catch (Exception e) {
                log.error("노쇼 처리 실패: {}", reservationId, e);
            }
        }
    }

    // 자동 이용 완료 처리
    @Scheduled(fixedDelay = 60000)
    public void processCompletions() {

        LocalDateTime now = LocalDateTime.now(KST);

        List<Reservation> reservations =
                reservationRepository.findAllByStatusAndEndAtLessThanEqual(
                        ReservationStatus.CHECKED_IN, now);

        for (Reservation reservation : reservations) {
            try {
                reservationStatusService.processCompletion(reservation.getId(), now);
            } catch (Exception e) {
                log.error("이용 완료 처리 실패: {}", reservation.getId(), e);
            }
        }
    }

    // 자동 노쇼 횟수 초기화
    @Scheduled(fixedDelay = 60000)
    public void processNoShowResets() {

        LocalDateTime now = LocalDateTime.now(KST);

        List<Long> memberIds = memberRepository.findNoShowResetMemberIds(now);

        for (Long memberId : memberIds) {
            try {
                reservationStatusService.processNoShowReset(memberId, now);
            } catch (Exception e) {
                log.error("노쇼 횟수 초기화 실패: {}", memberId, e);
            }
        }
    }
}
