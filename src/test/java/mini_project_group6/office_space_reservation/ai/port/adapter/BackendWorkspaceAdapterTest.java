package mini_project_group6.office_space_reservation.ai.port.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import mini_project_group6.office_space_reservation.ai.port.BookingCommandPort;
import mini_project_group6.office_space_reservation.ai.port.BookingQueryPort;
import mini_project_group6.office_space_reservation.ai.port.MemberStatusPort;
import mini_project_group6.office_space_reservation.ai.port.ResourceQueryPort;
import mini_project_group6.office_space_reservation.ai.port.ResourceType;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.AvailableResourceDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingItemRequest;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingResultDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.BookingSummaryDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CancelPreviewDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CancelResultDto;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.CreateBookingCommand;
import mini_project_group6.office_space_reservation.ai.port.dto.WorkspacePortDtos.MemberStatusDto;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * 실제 백엔드 JPA 도메인(Member, Room, Equipment, Reservation)과 AI Port 어댑터 연동 H2 테스트. 외부 Gemini API 호출 없이
 * 기본 test(H2) 프로필에서 실행됩니다.
 */
@SpringBootTest
@Transactional
class BackendWorkspaceAdapterTest {

    @Autowired private MemberStatusPort memberStatusPort;
    @Autowired private ResourceQueryPort resourceQueryPort;
    @Autowired private BookingQueryPort bookingQueryPort;
    @Autowired private BookingCommandPort bookingCommandPort;

    @Autowired private MemberRepository memberRepository;
    @Autowired private RoomRepository roomRepository;
    @Autowired private EquipmentRepository equipmentRepository;

    @Test
    void realBackendAdapterIsInjected_andHandlesFullBookingLifecycle() {
        assertThat(memberStatusPort).isInstanceOf(BackendWorkspaceAdapter.class);

        // 1. 실DB(H2)에 회원·회의실·장비 저장
        Member member = memberRepository.save(new Member("ai_tester", "encoded_pw"));
        Room room =
                roomRepository.save(
                        new Room(
                                "6인실 A",
                                3,
                                RoomType.MEETING_ROOM,
                                6,
                                new BigDecimal("5000.00"),
                                List.of("화이트보드", "TV"),
                                "테스트 회의실"));
        Equipment gear =
                equipmentRepository.save(new Equipment("빔프로젝터", new BigDecimal("1500.00"), 3));

        // 2. MemberStatusPort 실DB 조회 검증
        MemberStatusDto status = memberStatusPort.getMemberStatus(member.getMemberId());
        assertThat(status.name()).isEqualTo("ai_tester");
        assertThat(status.canBook()).isTrue();

        // 3. ResourceQueryPort 실DB 조회 검증 (30분당 요금 -> 시간당 변환 포함)
        LocalDate targetDate = LocalDate.now().plusDays(3);
        List<AvailableResourceDto> available =
                resourceQueryPort.findAvailableResources(
                        targetDate, LocalTime.of(14, 0), LocalTime.of(16, 0), null);
        assertThat(available)
                .anyMatch(r ->
                        r.resourceId().equals(room.getId())
                                && r.type() == ResourceType.ROOM
                                && r.hourlyAmount() == 10_000);
        assertThat(available)
                .anyMatch(r ->
                        r.resourceId().equals(gear.getId())
                                && r.type() == ResourceType.EQUIPMENT
                                && r.availableQuantity() == 3);

        // 4. BookingCommandPort 실DB 예약 생성 + 멱등성 검증
        CreateBookingCommand cmd =
                new CreateBookingCommand(
                        "idem-real-1",
                        List.of(new BookingItemRequest(room.getId(), 1)),
                        targetDate.atTime(14, 0),
                        targetDate.atTime(16, 0),
                        null);
        BookingResultDto created = bookingCommandPort.createBooking(member.getMemberId(), cmd);
        BookingResultDto duplicate = bookingCommandPort.createBooking(member.getMemberId(), cmd);

        assertThat(created.success()).isTrue();
        assertThat(created.chargedAmount()).isEqualTo(20_000);
        assertThat(duplicate.bookingId()).isEqualTo(created.bookingId());

        // 5. BookingQueryPort 목록 조회 + 취소 미리보기 + 취소 실행
        List<BookingSummaryDto> myBookings =
                bookingQueryPort.getMyBookings(member.getMemberId(), null, null, null, 5);
        assertThat(myBookings).hasSize(1);
        assertThat(myBookings.get(0).bookingId()).isEqualTo(created.bookingId());

        CancelPreviewDto preview =
                bookingQueryPort.previewCancel(member.getMemberId(), created.bookingId());
        assertThat(preview.cancellable()).isTrue();

        CancelResultDto cancelled =
                bookingCommandPort.cancelBooking(
                        member.getMemberId(), "idem-cancel-1", created.bookingId());
        assertThat(cancelled.success()).isTrue();
    }
}
