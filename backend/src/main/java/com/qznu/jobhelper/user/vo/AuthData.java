package com.qznu.jobhelper.user.vo;

/**
 * 注册、登录共用的认证响应。
 *
 * <p>前端只持久化 token、昵称和角色；真正的账号状态、权限与配额
 * 仍由后端在每次请求时查询数据库决定。</p>
 *
 * @param token    短期 JWT，用于后续请求的 Authorization 头
 * @param nickname 展示昵称，可为空
 * @param role     前端导航用的角色快照，服务端不会据此放行
 */
public record AuthData(String token, String nickname, String role) {
}
