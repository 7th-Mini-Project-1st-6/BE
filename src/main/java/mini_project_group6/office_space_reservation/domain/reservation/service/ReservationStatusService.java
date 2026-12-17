package mini_project_group6.office_space_reservation.domain.reservation.service;

import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.reservation.entity.Reservation;
import mini_project_group6.office_space_reservation.domain.reservation.repository.ReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReservationStatusService {

    private final ReservationRepository reservationRepository;
    private final MemberRepository memberRepository;

    // 노쇼 처리 및 회원 제재
    @Transactional
    public void processNoShow(Long reservationId, Long memberId, LocalDateTime now) {

        Member member = memberRepository.findMemberForUpdate(memberId).orElseThrow();

        Reservation reservation =
                reservationRepository.findByIdForUpdate(reservationId).orElse(null);

        if (reservation == null || !memberId.equals(reservation.getMember().getMemberId())) {
            return;
        }

        if (reservation.markNoShow(now)) {
            member.recordNoShow(now);
        }
    }

    // 이용 완료 처리
    @Transactional
    public void processCompletion(Long reservationId, LocalDateTime now) {

        Reservation reservation =
                reservationRepository.findByIdForUpdate(reservationId).orElse(null);

        if (reservation != null) {
            reservation.complete(now);
        }
    }

    // 회원 노쇼 횟수 초기화
    @Transactional
    public void processNoShowReset(Long memberId, LocalDateTime now) {

        memberRepository
                .findMemberForUpdate(memberId)
                .ifPresent(member -> member.resetNoShowIfNeeded(now));
    }
}
