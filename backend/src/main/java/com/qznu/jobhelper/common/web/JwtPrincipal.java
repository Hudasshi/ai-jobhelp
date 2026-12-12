package com.qznu.jobhelper.common.web;

import java.time.Instant;

/**
 * JWT 解析后的可信身份快照。
 *
 * <p>它只承载认证需要的最小字段。真正的角色与账号状态仍会在每次请求时
 * 从数据库重新查询，因此不能把这里的 role 当作长期授权依据。</p>
 *
 * @param userId    用户主键
 * @param role      Token 签发时的角色快照
 * @param issuedAt  签发时间
 * @param expiresAt 过期时间下·
 */
public record JwtPrincipal(Long userId, String role, Instant issuedAt, Instant expiresAt) {
}
