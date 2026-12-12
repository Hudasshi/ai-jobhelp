package com.qznu.jobhelper.user.controller;

import com.qznu.jobhelper.common.result.Result;
import com.qznu.jobhelper.common.web.RequestUtils;
import com.qznu.jobhelper.common.web.UserContext;
import com.qznu.jobhelper.user.dto.ChangePasswordRequest;
import com.qznu.jobhelper.user.dto.DeleteOwnDataRequest;
import com.qznu.jobhelper.user.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 个人资料、改密和注销接口。
 */
@RestController
@RequestMapping("/api/user")
public class UserController {

    private final AuthService authService;

    public UserController(AuthService authService) {
        this.authService = authService;
    }

    /** 查询当前登录用户的脱敏资料，不返回密码字段。 */
    @GetMapping("/profile")
    public Result<Map<String, Object>> profile() {
        return Result.ok(authService.profile(UserContext.requireUserId()));
    }

    /**
     * 修改当前用户密码。服务层会先校验旧密码，再用 BCrypt 保存新密码。
     */
    @PutMapping("/password")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(UserContext.requireUserId(), request);
        return Result.ok();
    }

    /**
     * 注销当前账号并清理个人业务数据。
     *
     * <p>必须提交与账号一致的用户名作为二次确认，防止误触；实际清理、
     * 文件删除和运行中任务退款由 AccountPurgeService 按事务边界执行。</p>
     */
    @DeleteMapping("/data")
    public Result<Map<String, Object>> deleteOwnData(
            @Valid @RequestBody DeleteOwnDataRequest request,
            HttpServletRequest servletRequest) {
        return Result.ok(authService.deleteOwnData(
                UserContext.requireUserId(),
                request.username(),
                RequestUtils.clientIp(servletRequest)
        ));
    }
}
