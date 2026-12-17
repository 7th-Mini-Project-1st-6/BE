package mini_project_group6.office_space_reservation.domain.member;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByUsername(String username);

    Optional<Member> findByEmail(String email);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    // 예약 시 회원 Pessimistic Lock 적용
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Member m WHERE id(m) = :id")
    Optional<Member> findMemberForUpdate(@Param("id") Long id);

    // 비밀번호 재설정 시 회원 Pessimistic Lock 적용
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Member m WHERE m.email = :email")
    Optional<Member> findByEmailForUpdate(@Param("email") String email);

    // 노쇼 횟수 초기화 대상 조회
    @Query(
            """
            SELECT m.memberId FROM Member m
            WHERE m.noShowResetAt <= :now
            """)
    List<Long> findNoShowResetMemberIds(@Param("now") LocalDateTime now);

    // Pro 이용 기간이 만료된 회원 ID 조회
    @Query(
            """
            SELECT m.memberId FROM Member m
            WHERE m.grade = :grade
            AND m.proExpiresAt <= :now
            """)
    List<Long> findExpiredProMemberIds(
            @Param("grade") MemberGrade grade, @Param("now") LocalDateTime now);
}
