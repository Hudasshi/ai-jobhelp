package com.qznu.jobhelper.ability.controller;

import com.qznu.jobhelper.ability.dto.AbilityRequest;
import com.qznu.jobhelper.ability.dto.EnabledRequest;
import com.qznu.jobhelper.ability.service.AbilityService;
import com.qznu.jobhelper.common.result.Result;
import com.qznu.jobhelper.common.web.UserContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 能力库接口。
 */
@Validated
@RestController
@RequestMapping("/api/ability")
public class AbilityController {

    private final AbilityService abilityService;

    public AbilityController(AbilityService abilityService) {
        this.abilityService = abilityService;
    }

    /**
     * 返回六类能力条目的字段定义、必填规则和下拉选项，供前端动态渲染表单。
     */
    @GetMapping("/field-spec")
    public Result<Map<String, Object>> fieldSpec() {
        return Result.ok(abilityService.fieldSpec());
    }

    /** 手工新增一条能力，默认状态为已确认且启用。 */
    @PostMapping
    public Result<Map<String, Object>> create(@Valid @RequestBody AbilityRequest request) {
        return Result.ok(abilityService.create(UserContext.requireUserId(), request));
    }

    /** 修改本人能力条目，服务层会再次校验条目归属和字段契约。 */
    @PutMapping
    public Result<Map<String, Object>> update(@Valid @RequestBody AbilityRequest request) {
        return Result.ok(abilityService.update(UserContext.requireUserId(), request));
    }

    /**
     * 分页查询本人能力库，可按类型、确认状态、启停状态和关键词筛选。
     */
    @GetMapping
    public Result<Map<String, Object>> list(
            @RequestParam(required = false) String entryType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer enabled,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size) {
        return Result.ok(abilityService.list(
                UserContext.requireUserId(), entryType, status, enabled, keyword, page, size));
    }

    /** 查询单条能力详情，非本人条目统一按无权访问处理。 */
    @GetMapping("/{id}")
    public Result<Map<String, Object>> get(@PathVariable Long id) {
        return Result.ok(abilityService.get(UserContext.requireUserId(), id));
    }

    /** 逻辑删除本人能力条目；重复删除按幂等成功处理。 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        abilityService.delete(UserContext.requireUserId(), id);
        return Result.ok();
    }

    /** 启停已确认条目；待确认条目必须先确认后才能进入简历生成。 */
    @PutMapping("/{id}/enabled")
    public Result<Void> enabled(@PathVariable Long id,
                                @Valid @RequestBody EnabledRequest request) {
        abilityService.setEnabled(UserContext.requireUserId(), id, request.enabled());
        return Result.ok();
    }

    /** 确认 AI 解析产生的待确认条目。 */
    @PutMapping("/{id}/confirm")
    public Result<Void> confirm(@PathVariable Long id) {
        abilityService.confirm(UserContext.requireUserId(), id);
        return Result.ok();
    }

    /** 拒绝并删除待确认条目，避免无效内容污染能力库。 */
    @PutMapping("/{id}/reject")
    public Result<Void> reject(@PathVariable Long id) {
        abilityService.reject(UserContext.requireUserId(), id);
        return Result.ok();
    }
}
