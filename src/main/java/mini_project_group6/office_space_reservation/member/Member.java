package mini_project_group6.office_space_reservation.member;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "members")
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long memberId;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    @Column(nullable = false)
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberGrade grade;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberStatus status = MemberStatus.ACTIVE;

    @Column(nullable = false)
    private int noShowCount = 0;

    private LocalDateTime suspendedUntil;

    private LocalDateTime noShowResetAt;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Member() {}

    public Member(String username, String password) {
        this.username = username;
        this.password = password;
        this.grade = MemberGrade.BASIC;
        this.status = MemberStatus.ACTIVE;
        this.noShowCount = 0;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getMemberId() {
        return memberId;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public MemberGrade getGrade() {
        return grade;
    }

    public MemberStatus getStatus() {
        return status;
    }

    public int getNoShowCount() {
        return noShowCount;
    }

    public LocalDateTime getSuspendedUntil() {
        return suspendedUntil;
    }

    public LocalDateTime getNoShowResetAt() {
        return noShowResetAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    // 노쇼 횟수 초기화
    public void resetNoShowIfNeeded(LocalDateTime now) {

        if (this.noShowResetAt != null && !now.isBefore(this.noShowResetAt)) {

            this.noShowCount = 0;
            this.suspendedUntil = null;
            this.noShowResetAt = null;
        }
    }

    // 노쇼 횟수 누적 및 이용 정지
    public void recordNoShow(LocalDateTime now) {

        resetNoShowIfNeeded(now);

        this.noShowCount++;

        if (this.noShowCount >= 3) {
            this.suspendedUntil = now.plusDays(7);
            this.noShowResetAt = this.suspendedUntil.plusMonths(1);
        }
    }
}
