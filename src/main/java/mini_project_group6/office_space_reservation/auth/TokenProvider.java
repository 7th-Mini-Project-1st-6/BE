package mini_project_group6.office_space_reservation.auth;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TokenProvider {

    /** 토큰 버전을 담는 항목의 이름 */
    public static final String VERSION_CLAIM = "ver";

    private final JwtEncoder jwtEncoder;
    private final AuthProperties properties;

    // 로그인 ID와 토큰 버전만 넣는다. 역할과 회원 상태는 요청마다 DB에서 조회한다.
    public String createToken(String username, int tokenVersion) {
        Instant now = Instant.now();
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .subject(username)
                        .claim(VERSION_CLAIM, tokenVersion)
                        .issuedAt(now)
                        .expiresAt(now.plus(properties.tokenValidity()))
                        .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public long getValiditySeconds() {
        return properties.tokenValidity().toSeconds();
    }
}
