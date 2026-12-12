package com.qznu.jobhelper.diagnosis.controller;

import com.qznu.jobhelper.common.result.Result;
import com.qznu.jobhelper.common.web.UserContext;
import com.qznu.jobhelper.diagnosis.dto.AdoptRequest;
import com.qznu.jobhelper.diagnosis.dto.CreateDiagnosisRequest;
import com.qznu.jobhelper.diagnosis.service.DiagnosisService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 简历诊断接口，异步任务由 GET /api/task/{taskId} 轮询。 */
@Validated
@RestController
@RequestMapping("/api/diagnose")
public class DiagnosisController {

    private final DiagnosisService diagnosisService;

    public DiagnosisController(DiagnosisService diagnosisService) {
        this.diagnosisService = diagnosisService;
    }

    /**
     * 创建异步诊断任务。提交时会冻结简历条目和可选 JD，
     * 前端应根据返回的 taskId 轮询任务状态。
     */
    @PostMapping
    public Result<Map<String, Object>> create(
            @Valid @RequestBody CreateDiagnosisRequest request) {
        return Result.ok(diagnosisService.create(UserContext.requireUserId(), request));
    }

    /** 分页查询本人诊断历史，可按 success/degraded/failed 过滤。 */
    @GetMapping("/page")
    public Result<Map<String, Object>> page(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size) {
        return Result.ok(diagnosisService.page(
                UserContext.requireUserId(), status, page, size));
    }

    /** 查询诊断报告详情；过期、失败无正文或不属于本人时按统一错误处理。 */
    @GetMapping("/{id}")
    public Result<Map<String, Object>> get(@PathVariable Long id) {
        return Result.ok(diagnosisService.get(UserContext.requireUserId(), id));
    }

    /**
     * 采纳或取消采纳报告中的单条改写建议。
     * 该标记直接写入报告 JSON，不影响原简历版本。
     */
    @PutMapping("/{id}/items/{entryId}/adopt")
    public Result<Map<String, Object>> adopt(@PathVariable Long id,
                                             @PathVariable Long entryId,
                                             @Valid @RequestBody AdoptRequest request) {
        return Result.ok(diagnosisService.adopt(
                UserContext.requireUserId(), id, entryId, request));
    }
}
