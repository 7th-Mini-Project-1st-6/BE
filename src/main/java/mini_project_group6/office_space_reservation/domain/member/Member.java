package mini_project_group6.office_space_reservation.domain.member;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.ColumnDefault;

// 크레딧 잔액 관리
@Check(name = "ck_member_credit_balance", constraints = "credit_balance >= 0")
@Entity
@Table(
        name = "member",
        uniqueConstraints =
                @UniqueConstraint(name = Member.EMAIL_UNIQUE_KEY, columnNames = "email"))
public class Member {

    static final String EMAIL_UNIQUE_KEY = "uq_member_email";
    // 신규 충전 후 최대 보유 가능 크레딧
    public static final long MAX_CHARGE_BALANCE = 100000L;
    // Pro 30일 이용권 가격
    public static final long PRO_SUBSCRIPTION_PRICE = 99000L;
    // Pro 이용 기간
    public static final int PRO_SUBSCRIPTION_DAYS = 30;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id") // 다른 테이블과 같이 기본키 컬럼 이름은 id로 쓴다.
    private Long memberId;

    @Column(nullable = false, unique = true, length = 50)
    private String username;

    @Column(nullable = false)
    private String password;

    // 회원가입에서는 필수지만, 이름과 이메일 없이 만든 회원도 있어 DB에서는 빈 값을 허용한다.
    @Column(length = 100)
    private String name;

    private String email;

    // 숫자만 저장한다.
    @Column(length = 11)
    private String phone;

    // 서비스에서 사용하는 별명
    @Column(length = 50)
    private String nickname;

    // 프로필 이미지 URL
    @Column(length = 500)
    private String profileImageUrl;

    // 비밀번호를 바꾸면 1 올린다. 토큰에 담긴 값과 다르면 그 토큰은 쓸 수 없다.
    @ColumnDefault("0")
    @Column(nullable = false)
    private int tokenVersion = 0;

    // 기존 회원에게 ADMIN이 들어가지 않도록 DB 기본값을 정해 둔다.
    @Enumerated(EnumType.STRING)
    @ColumnDefault("'MEMBER'")
    @Column(nullable = false, length = 20)
    private MemberRole role = MemberRole.MEMBER;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberGrade grade;

    // Pro 이용 시작 시각 (KST)
    @Column(name = "pro_started_at")
    private LocalDateTime proStartedAt;

    // Pro 이용 만료 시각 (KST)
    @Column(name = "pro_expires_at")
    private LocalDateTime proExpiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberStatus status = MemberStatus.ACTIVE;

    @Column(nullable = false)
    private int noShowCount = 0;

    // 회원 보유 크레딧
    @ColumnDefault("0")
    @Column(name = "credit_balance", nullable = false)
    private long creditBalance = 0L;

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

    public Member(String username, String password, String name, String email, String phone) {
        this(username, password);
        this.name = name;
        this.email = email;
        this.phone = phone;
    }

    public static Member createAdmin(String username, String password) {
        Member member = new Member(username, password);
        member.role = MemberRole.ADMIN;
        return member;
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

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public String getNickname() {
        return nickname;
    }

    public String getProfileImageUrl() {
        return profileImageUrl;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public MemberRole getRole() {
        return role;
    }

    public MemberGrade getGrade() {
        return grade;
    }

    // Pro 이용 시작 시각 조회
    public LocalDateTime getProStartedAt() {
        return proStartedAt;
    }

    // Pro 이용 만료 시각 조회
    public LocalDateTime getProExpiresAt() {
        return proExpiresAt;
    }

    public MemberStatus getStatus() {
        return status;
    }

    public int getNoShowCount() {
        return noShowCount;
    }

    public long getCreditBalance() {
        return creditBalance;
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

    // 비밀번호 변경 (기존 토큰도 함께 무효로 만든다)
    public void changePassword(String encodedPassword) {
        this.password = encodedPassword;
        this.tokenVersion++;
    }

    // 회원 프로필 수정
    public void updateProfile(String nickname, String profileImageUrl) {

        if (nickname != null) {
            this.nickname = nickname;
        }

        if (profileImageUrl != null) {
            this.profileImageUrl = profileImageUrl;
        }
    }

    // 회원 등급 변경 (이미 한 예약은 예약 당시 등급의 요금을 유지한다)
    public void changeGrade(MemberGrade grade) {
        this.grade = grade;
    }

    // Pro 이용권 활성화 및 30일 이용 기간 설정
    public void activatePro(LocalDateTime now) {

        if (now == null) {
            throw new IllegalArgumentException("Pro 이용 시작 시각이 필요합니다.");
        }

        if (isProActive(now)) {
            throw new IllegalStateException("이미 Pro 이용 기간 중입니다.");
        }

        this.grade = MemberGrade.PRO;
        this.proStartedAt = now;

        this.proExpiresAt = now.toLocalDate().plusDays(PRO_SUBSCRIPTION_DAYS).atStartOfDay();
    }

    // 현재 시각 기준 Pro 이용 가능 여부 확인
    public boolean isProActive(LocalDateTime now) {

        return this.grade == MemberGrade.PRO
                && this.proStartedAt != null
                && this.proExpiresAt != null
                && !now.isBefore(this.proStartedAt)
                && now.isBefore(this.proExpiresAt);
    }

    // Pro 이용 기간 만료 시 Basic으로 자동 전환
    public boolean expireProIfNeeded(LocalDateTime now) {

        if (this.grade == MemberGrade.PRO
                && this.proExpiresAt != null
                && !now.isBefore(this.proExpiresAt)) {

            this.grade = MemberGrade.BASIC;

            return true;
        }

        return false;
    }

    // Pro 이용 기간을 고려한 실제 유효 회원 등급 조회
    public MemberGrade getEffectiveGrade(LocalDateTime now) {

        return isProActive(now) ? MemberGrade.PRO : MemberGrade.BASIC;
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

            // 기존 정지 기간이 남아 있으면 종료 시각에서 168시간 연장한다.
            if (this.suspendedUntil != null && now.isBefore(this.suspendedUntil)) {
                this.suspendedUntil = this.suspendedUntil.plusHours(168);
            } else {
                // 정지 기간이 끝났지만 초기화 전이라면 다시 168시간 정지한다.
                this.suspendedUntil = now.plusHours(168);
            }

            // 노쇼 횟수 초기화 예정일도 새 정지 종료일 기준으로 갱신한다.
            this.noShowResetAt = this.suspendedUntil.plusHours(720);
        }
    }

    // 최대 보유 한도를 검증한 후 크레딧 충전
    public void chargeCredit(long amount) {

        if (amount <= 0) {
            throw new IllegalArgumentException("충전할 크레딧은 0보다 커야 합니다.");
        }

        if (amount > MAX_CHARGE_BALANCE - this.creditBalance) {
            throw new IllegalStateException("충전 후 보유 크레딧은 100,000을 초과할 수 없습니다.");
        }

        this.creditBalance += amount;
    }

    // 크레딧 차감
    public void deductCredit(long amount) {

        if (amount <= 0) {
            throw new IllegalArgumentException("차감할 크레딧은 0보다 커야 합니다.");
        }

        if (this.creditBalance < amount) {
            throw new IllegalStateException("보유 크레딧이 부족합니다.");
        }

        this.creditBalance -= amount;
    }

    // 크레딧 반환 (신규 충전 상한 미적용)
    public void restoreCredit(long amount) {

        if (amount <= 0) {
            throw new IllegalArgumentException("복구할 크레딧은 0보다 커야 합니다.");
        }

        this.creditBalance = Math.addExact(this.creditBalance, amount);
    }
}
