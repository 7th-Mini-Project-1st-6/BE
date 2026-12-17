package mini_project_group6.office_space_reservation.auth;

import java.util.Collection;
import java.util.List;
import lombok.Getter;
import mini_project_group6.office_space_reservation.domain.member.Member;
import mini_project_group6.office_space_reservation.domain.member.MemberRole;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** 로그인한 회원. 컨트롤러에서 @AuthenticationPrincipal CustomUserDetails로 받을 수 있다. */
@Getter
public class CustomUserDetails implements UserDetails {

    private final Long memberId;
    private final String username;
    private final String password;
    private final MemberRole role;
    private final int tokenVersion;

    public CustomUserDetails(Member member) {
        this.memberId = member.getMemberId();
        this.username = member.getUsername();
        this.password = member.getPassword();
        this.role = member.getRole();
        this.tokenVersion = member.getTokenVersion();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }
}
