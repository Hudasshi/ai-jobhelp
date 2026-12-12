package com.qznu.jobhelper.common.web;

import com.qznu.jobhelper.common.exception.AuthException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/**
 * JWT 生成与校验工具。
 *
 * <p>使用 HS256 对称签名，密钥至少 32 字节。签发时间与过期判断都依赖注入的
 * {@link Clock}，这样测试可以固定时间，生产环境则统一使用上海时区。</p>
 */
public class JwtUtil {

    /** HMAC 签名密钥。 */
    private final SecretKey key;
    /** Token 有效天数。 */
    private final long expireDays;
    /** 统一时间源，避免不同机器时区导致过期判断漂移。 */
    private final Clock clock;

    /**
     * @param secret     application.yml 中配置的 JWT 密钥
     * @param expireDays 有效天数，必须大于 0
     * @param clock      统一时间源
     */
    public JwtUtil(String secret, long expireDays, Clock clock) {
        if (secret == null) {
            throw new IllegalArgumentException("JWT secret must not be null");
        }
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalArgumentException("JWT secret must be at least 32 bytes");
        }
        if (expireDays <= 0) {
            throw new IllegalArgumentException("JWT expireDays must be positive");
        }
        this.key = Keys.hmacShaKeyFor(secretBytes);
        this.expireDays = expireDays;
        this.clock = clock;
        validateSecret();
    }

    /**
     * 再次确认底层密钥强度，防止配置被替换成过短的字符串。
     */
    public void validateSecret() {
        byte[] encoded = key.getEncoded();
        if (encoded == null || encoded.length < 32) {
            throw new IllegalStateException("JWT secret must be at least 32 bytes");
        }
    }

    /**
     * 为用户签发 Token。subject 保存 userId，role 仅作为签发表情快照；
     * 每次请求仍会回查数据库，所以禁用或注销可以立即生效。
     */
    public String generate(Long userId, String role) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(expireDays, ChronoUnit.DAYS);
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("role", role)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /**
     * 校验签名、有效期并解析出身份信息。
     *
     * <p>任何解析失败都统一转换为 {@link AuthException}，不把 JWT 库的底层异常
     * 暴露给控制器或前端。</p>
     */
    public JwtPrincipal parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            Date issuedAt = claims.getIssuedAt();
            Date expiresAt = claims.getExpiration();
            if (issuedAt == null || expiresAt == null) {
                throw new AuthException();
            }
            return new JwtPrincipal(
                    Long.valueOf(claims.getSubject()),
                    claims.get("role", String.class),
                    issuedAt.toInstant(),
                    expiresAt.toInstant()
            );
        } catch (JwtException | IllegalArgumentException ex) {
            throw new AuthException();
        }
    }
}
