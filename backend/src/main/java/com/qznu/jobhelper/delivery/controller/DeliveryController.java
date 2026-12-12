package com.qznu.jobhelper.delivery.controller;

import com.qznu.jobhelper.common.result.Result;
import com.qznu.jobhelper.common.web.UserContext;
import com.qznu.jobhelper.delivery.dto.CreateDeliveryRequest;
import com.qznu.jobhelper.delivery.dto.DeliveryStatusRequest;
import com.qznu.jobhelper.delivery.dto.ParseJobDescriptionRequest;
import com.qznu.jobhelper.delivery.dto.UpdateDeliveryRequest;
import com.qznu.jobhelper.delivery.service.DeliveryService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 用户投递看板接口。
 *
 * <p>所有请求的归属用户都从 JWT 上下文读取，客户端不能通过 userId 参数选择其他
 * 用户的数据。</p>
 */
@RestController
@RequestMapping("/api/delivery")
public class DeliveryController {

    private final DeliveryService deliveryService;

    public DeliveryController(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    /** 返回完整投递看板、六态计数和面试转化率等聚合信息。 */
    @GetMapping("/list")
    public Result<Map<String, Object>> list() {
        return Result.ok(deliveryService.list(UserContext.requireUserId()));
    }

    /** 返回未来 24 小时内的笔试/面试和临近截止日期的派生待办。 */
    @GetMapping("/todo")
    public Result<List<Map<String, Object>>> todo() {
        return Result.ok(deliveryService.todo(UserContext.requireUserId()));
    }

    /** 查询单条投递详情，包含岗位 JD 和最近一次模拟面试状态。 */
    @GetMapping("/{id}")
    public Result<Map<String, Object>> get(@PathVariable Long id) {
        return Result.ok(deliveryService.get(UserContext.requireUserId(), id));
    }

    /**
     * 新建投递。投递记录与岗位目标在同一事务中写入，
     * 同一公司同一岗位会复用岗位目标而不是重复创建。
     */
    @PostMapping
    public Result<Map<String, Object>> create(
            @Valid @RequestBody CreateDeliveryRequest request) {
        return Result.ok(deliveryService.create(UserContext.requireUserId(), request));
    }

    /** 完整更新投递；若状态发生变化，仍必须通过六态迁移矩阵校验。 */
    @PutMapping
    public Result<Map<String, Object>> update(
            @Valid @RequestBody UpdateDeliveryRequest request) {
        return Result.ok(deliveryService.update(UserContext.requireUserId(), request));
    }

    /** 逻辑删除本人投递记录，重复删除按幂等成功处理。 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        deliveryService.delete(UserContext.requireUserId(), id);
        return Result.ok();
    }

    /**
     * 同步解析 JD 并回填岗位目标。成功会消耗一次 AI 配额，
     * 模型输出不合格时自动回退本地规则解析。
     */
    @PostMapping("/parse-jd")
    public Result<Map<String, Object>> parseJd(
            @Valid @RequestBody ParseJobDescriptionRequest request) {
        return Result.ok(deliveryService.parseJobDescription(
                UserContext.requireUserId(), request));
    }

    /** 单独推进投递状态，服务层会记录状态变更历史。 */
    @PutMapping("/{id}/status")
    public Result<Void> changeStatus(@PathVariable Long id,
                                     @Valid @RequestBody DeliveryStatusRequest request) {
        deliveryService.changeStatus(UserContext.requireUserId(), id, request);
        return Result.ok();
    }
}
