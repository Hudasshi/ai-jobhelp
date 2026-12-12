package com.qznu.jobhelper.resume.controller;

import com.qznu.jobhelper.common.result.Result;
import com.qznu.jobhelper.common.web.UserContext;
import com.qznu.jobhelper.resume.dto.GenerateResumeRequest;
import com.qznu.jobhelper.resume.dto.ResumeSaveRequest;
import com.qznu.jobhelper.resume.service.ResumeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * 简历上传、生成和版本接口。
 */
@Validated
@RestController
@RequestMapping("/api/resume")
public class ResumeController {

    private final ResumeService resumeService;

    public ResumeController(ResumeService resumeService) {
        this.resumeService = resumeService;
    }

    /**
     * 上传 PDF/DOCX/TXT 并创建解析任务。
     *
     * <p>接口只返回 taskId，真正的文本提取、AI 结构化解析和待确认能力条目
     * 写入由后台任务完成，前端通过任务轮询获取进度。</p>
     */
    @PostMapping("/parse")
    public Result<Map<String, Object>> parse(@RequestPart("file") MultipartFile file) {
        return Result.ok(resumeService.parseUpload(UserContext.requireUserId(), file));
    }

    /**
     * 将上传、AI 生成或诊断合成结果保存为一个不可变简历版本。
     */
    @PostMapping
    public Result<Map<String, Object>> save(@Valid @RequestBody ResumeSaveRequest request) {
        return Result.ok(resumeService.saveVersion(UserContext.requireUserId(), request));
    }

    /** 分页查询本人的简历版本，按最近更新时间倒序。 */
    @GetMapping("/list")
    public Result<Map<String, Object>> list(
            @RequestParam(defaultValue = "1") @Min(1) long page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size) {
        return Result.ok(resumeService.list(UserContext.requireUserId(), page, size));
    }

    /** 查询简历详情，包含结构化条目和 Markdown 预览正文。 */
    @GetMapping("/{id}")
    public Result<Map<String, Object>> get(@PathVariable Long id) {
        return Result.ok(resumeService.get(UserContext.requireUserId(), id));
    }

    /** 逻辑删除简历版本，并断开来历条目对旧版本的引用。 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        resumeService.delete(UserContext.requireUserId(), id);
        return Result.ok();
    }

    /**
     * 根据已确认能力条目生成新简历草稿。
     * 生成过程是异步任务，返回 taskId 供前端轮询。
     */
    @PostMapping("/generate")
    public Result<Map<String, Object>> generate(@Valid @RequestBody GenerateResumeRequest request) {
        return Result.ok(resumeService.generateDraft(UserContext.requireUserId(), request));
    }
}
