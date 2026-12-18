package mini_project_group6.office_space_reservation.config;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mini_project_group6.office_space_reservation.domain.equipment.entity.Equipment;
import mini_project_group6.office_space_reservation.domain.equipment.repository.EquipmentRepository;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRepository;
import mini_project_group6.office_space_reservation.domain.payment.service.PaymentService;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationCreateRequest;
import mini_project_group6.office_space_reservation.domain.reservation.dto.ReservationResponse;
import mini_project_group6.office_space_reservation.domain.reservation.service.ReservationService;
import mini_project_group6.office_space_reservation.domain.room.entity.Room;
import mini_project_group6.office_space_reservation.domain.room.entity.RoomType;
import mini_project_group6.office_space_reservation.domain.room.repository.RoomRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 개발·시연용 테스트 데이터를 넣는다. seed 프로필을 켰을 때만 실행된다. (IntelliJ Active profiles: test,seed)
 *
 * <p>회원 12명, 회의실 12개, 장비 6개, 예약 3건을 만든다. user01이 이미 있으면 아무것도 하지 않는다.
 */
@Slf4j
@Component
@Profile("seed")
@RequiredArgsConstructor
public class DataInitRunner implements ApplicationRunner {

    // 시드 회원의 공통 비밀번호
    static final String PASSWORD = "test1234!";

    // 시드 회원에게 넣어 두는 크레딧. 충전 API가 없어 결제를 시험하려면 필요하다.
    private static final long INITIAL_CREDIT = 100_000L;

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final MemberRepository memberRepository;
    private final RoomRepository roomRepository;
    private final EquipmentRepository equipmentRepository;
    private final ReservationService reservationService;
    private final PaymentService paymentService;
    private final PasswordEncoder passwordEncoder;
    private final JsonMapper jsonMapper;

    @Override
    public void run(ApplicationArguments args) {
        if (memberRepository.existsByUsername("user01")) {
            log.info("[시드] 테스트 데이터가 이미 있어 건너뜁니다.");
            return;
        }

        List<Member> members = createMembers();
        List<Room> rooms = createRooms();
        List<Equipment> equipment = createEquipment();
        List<ReservationResponse> reservations = createReservations(members, rooms, equipment);

        log.info(
                "[시드] 회원 {}명, 회의실 {}개, 장비 {}개, 예약 {}건을 만들었습니다. 비밀번호는 모두 {} 입니다.",
                members.size(),
                rooms.size(),
                equipment.size(),
                reservations.size(),
                PASSWORD);
    }

    // 회원 12명: user01~user08은 BASIC, user09~user12는 PRO
    private List<Member> createMembers() {
        String[] names = {
            "김민준", "이서연", "박도윤", "최지우", "정하준", "강서윤",
            "조은우", "윤지민", "장시우", "임하은", "한유준", "오수아"
        };
        String encodedPassword = passwordEncoder.encode(PASSWORD);

        List<Member> members = new ArrayList<>();
        for (int i = 1; i <= names.length; i++) {
            String username = String.format("user%02d", i);
            Member member =
                    new Member(
                            username,
                            encodedPassword,
                            names[i - 1],
                            username + "@test.com",
                            String.format("0101000%04d", i));
            if (i >= 9) {
                member.activatePro(LocalDateTime.now(KST));
            }
            member.restoreCredit(INITIAL_CREDIT);
            members.add(member);
        }
        return memberRepository.saveAll(members);
    }

    // 회의실 6개 + 1인 좌석 6개
    private List<Room> createRooms() {
        List<String> basic = List.of("화이트보드", "TV");
        List<String> video = List.of("화이트보드", "TV", "화상회의 장비");
        List<String> large = List.of("화이트보드", "빔 스크린", "음향 시설");
        List<String> seat = List.of("콘센트", "개인 조명");
        List<String> seatMonitor = List.of("콘센트", "개인 조명", "모니터");

        return roomRepository.saveAll(
                List.of(
                        meetingRoom("회의실 A", 2, 4, 5_000L, basic, "4인 소형 회의실"),
                        meetingRoom("회의실 B", 2, 6, 7_000L, basic, "6인 회의실"),
                        meetingRoom("회의실 C", 3, 8, 10_000L, video, "화상회의가 가능한 8인 회의실"),
                        meetingRoom("회의실 D", 3, 10, 12_000L, video, "10인 회의실"),
                        meetingRoom("세미나실 E", 4, 16, 16_000L, large, "발표와 세미나용 공간"),
                        meetingRoom("대회의실 F", 5, 20, 20_000L, large, "20인 대회의실"),
                        seat("좌석 1", 2, 1_000L, seat),
                        seat("좌석 2", 2, 1_000L, seat),
                        seat("좌석 3", 2, 1_500L, seatMonitor),
                        seat("좌석 4", 3, 1_500L, seatMonitor),
                        seat("좌석 5", 3, 2_000L, seatMonitor),
                        seat("좌석 6", 3, 2_000L, seatMonitor)));
    }

    private static Room meetingRoom(
            String name,
            int floor,
            int capacity,
            long price,
            List<String> facilities,
            String description) {
        return new Room(
                name, floor, RoomType.MEETING_ROOM, capacity, price, facilities, description);
    }

    // 1인 좌석의 수용 인원은 반드시 1명이다.
    private static Room seat(String name, int floor, long price, List<String> facilities) {
        return new Room(name, floor, RoomType.SEAT, 1, price, facilities, "1인 집중 좌석");
    }

    // 장비 6개 (이름은 서로 달라야 한다)
    private List<Equipment> createEquipment() {
        return equipmentRepository.saveAll(
                List.of(
                        new Equipment("빔프로젝터", 3_000L, 3),
                        new Equipment("화상회의 카메라", 2_500L, 2),
                        new Equipment("무선 마이크", 1_000L, 4),
                        new Equipment("이동식 화이트보드", 500L, 5),
                        new Equipment("노트북", 4_000L, 2),
                        new Equipment("모니터", 1_500L, 4)));
    }

    // 예약 3건 (다음 날). 실제 예약·결제 서비스로 만들어 요금, 결제 기록, 크레딧, 재고가 API와 똑같이 맞는다.
    private List<ReservationResponse> createReservations(
            List<Member> members, List<Room> rooms, List<Equipment> equipment) {

        LocalDate tomorrow = LocalDate.now(KST).plusDays(1);
        Member user01 = members.get(0);
        Member user02 = members.get(1);
        Member user09 = members.get(8); // PRO
        Room roomA = rooms.get(0);
        Room roomC = rooms.get(2);
        Room seat1 = rooms.get(6);
        Equipment projector = equipment.get(0);

        // 1. user01: 회의실 C + 빔프로젝터 1개, 결제까지 해서 확정
        ReservationResponse paid =
                reservationService.createReservation(
                        user01.getMemberId(),
                        request(
                                roomC,
                                "주간 회의",
                                6,
                                tomorrow.atTime(10, 0),
                                tomorrow.atTime(12, 0),
                                List.of(Map.of("equipmentId", projector.getId(), "quantity", 1))));
        paymentService.payReservation(user01.getMemberId(), paid.getId());

        // 2. user09(PRO): 1인 좌석은 무료라 바로 확정
        ReservationResponse free =
                reservationService.createReservation(
                        user09.getMemberId(),
                        request(
                                seat1,
                                "개인 작업",
                                1,
                                tomorrow.atTime(13, 0),
                                tomorrow.atTime(15, 0),
                                List.of()));

        // 3. user02: 회의실 A, 결제하지 않아 결제 대기
        ReservationResponse pending =
                reservationService.createReservation(
                        user02.getMemberId(),
                        request(
                                roomA,
                                "팀 미팅",
                                3,
                                tomorrow.atTime(15, 0),
                                tomorrow.atTime(16, 0),
                                List.of()));

        return List.of(paid, free, pending);
    }

    // 예약 요청 DTO에 값을 넣는 생성자가 없어, 컨트롤러가 JSON을 받을 때처럼 JsonMapper로 만든다.
    private ReservationCreateRequest request(
            Room room,
            String title,
            int attendeeCount,
            LocalDateTime startAt,
            LocalDateTime endAt,
            List<Map<String, Object>> equipments) {
        return jsonMapper.convertValue(
                Map.of(
                        "roomId",
                        room.getId(),
                        "title",
                        title,
                        "attendeeCount",
                        attendeeCount,
                        "startAt",
                        startAt.toString(),
                        "endAt",
                        endAt.toString(),
                        "equipments",
                        equipments),
                ReservationCreateRequest.class);
    }
}
