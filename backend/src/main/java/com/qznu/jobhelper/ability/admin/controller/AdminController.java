package com.qznu.jobhelper.ability.admin.controller;

import com.qznu.jobhelper.ability.admin.dto.AdminDeleteUserRequest;
import com.qznu.jobhelper.ability.admin.dto.ConfigUpdateRequest;
import com.qznu.jobhelper.ability.admin.dto.QuotaOverrideRequest;
import com.qznu.jobhelper.ability.admin.dto.UserStatusRequest;
import com.qznu.jobhelper.ability.admin.service.AdminService;
import com.qznu.jobhelper.common.result.Result;
import com.qznu.jobhelper.common.web.RequestUtils;
import com.qznu.jobhelper.common.web.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
/**
 * 管理端接口。
 *
 * <p>AdminInterceptor 已拦截整个 /api/admin/** 路径；这里不重复解析角色，
 * 但写审计时仍使用当前 token 的 userId，保证操作者不可伪造。</p>
 */
@Validated
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    /** 管理端总览：用户、诊断、投递、AI 调用和成本统计。 */
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats(
            @RequestParam(defaultValue = "7") int days) {
        return Result.ok(adminService.stats(days));
    }

    /** 分页查询用户，支持用户名/昵称、状态和注册日期范围筛选。 */
    @GetMapping("/users")
    public Result<Map<String, Object>> users(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size) {
        return Result.ok(adminService.pageUsers(keyword, status, startDate, endDate, page, size));
    }

    /** 查询单个用户的脱敏资料、今日配额和最近三条诊断摘要。 */
    @GetMapping("/users/{id}")
    public Result<Map<String, Object>> user(@PathVariable Long id) {
        return Result.ok(adminService.userDetail(id));
    }

    /**
     * 调整用户每日 AI 配额上限。
     *
     * <p>只改上限，不重置当天已用次数；操作成功后写 quota_adjust 审计日志。</p>
     */
    @PutMapping("/users/{id}/quota")
    public Result<Map<String, Object>> quota(@PathVariable Long id,
                                             @Valid @RequestBody QuotaOverrideRequest request,
                                             HttpServletRequest servletRequest) {
        return Result.ok(adminService.adjustQuota(
                UserContext.requireUserId(), id, request,
                RequestUtils.clientIp(servletRequest)));
    }

    /** 禁用或启用用户；管理员不能禁用自己。 */
    @PutMapping("/users/{id}/status")
    public Result<Map<String, Object>> status(@PathVariable Long id,
                                              @Valid @RequestBody UserStatusRequest request,
                                              HttpServletRequest servletRequest) {
        return Result.ok(adminService.changeUserStatus(
                UserContext.requireUserId(), id, request,
                RequestUtils.clientIp(servletRequest)));
    }
    //删除用户
    @DeleteMapping("/users/{id}")
    public Result<Map<String, Object>> deleteUser(
            @PathVariable Long id,
            @Valid @RequestBody AdminDeleteUserRequest request,
            HttpServletRequest servletRequest) {
        return Result.ok(adminService.deleteUser(
                UserContext.requireUserId(),
                id,
                request.username(),
                RequestUtils.clientIp(servletRequest)));
    }

    /** 分页查询脱敏诊断记录，仅供管理端排障，不返回报告正文。 */
    @GetMapping("/diagnoses")
    public Result<Map<String, Object>> diagnoses(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size) {
        return Result.ok(adminService.pageDiagnoses(
                userId, status, startDate, endDate, page, size));
    }

    /** 分页查询 AI 调用元数据，支持场景、状态和日期范围筛选。 */
    @GetMapping("/ai-logs")
    public Result<Map<String, Object>> aiLogs(
            @RequestParam(required = false) String scene,
            @RequestParam(required = false) String status,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size) {
        return Result.ok(adminService.pageAiLogs(
                scene, status, startDate, endDate, page, size));
    }

    /** 分页查询系统审计日志，action/result 对应冻结的日志字典。 */
    @GetMapping("/logs")
    public Result<Map<String, Object>> logs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Integer result,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size) {
        return Result.ok(adminService.pageSystemLogs(
                action, result, startDate, endDate, page, size));
    }

    /** 返回系统配置白名单键及当前生效值。 */
    @GetMapping("/configs")
    public Result<Map<String, Object>> configs() {
        return Result.ok(adminService.configs());
    }

    /**
     * 批量更新系统配置。服务层先全量校验，再由配置服务单事务写入并刷新缓存。
     */
    @PutMapping("/configs")
    public Result<Map<String, Object>> configs(
            @Valid @RequestBody ConfigUpdateRequest request) {
        return Result.ok(adminService.updateConfigs(request));
    }
}
