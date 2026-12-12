package com.qznu.jobhelper.delivery.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 编辑投递请求。接口契约规定 id 放在请求体中，因为编辑路径固定为 PUT /api/delivery。
 *
 * <p>这里刻意不使用 record：契约要求区分“status 字段未出现”和“status 字段出现但值为
 * null”。record 构造器无法保留属性是否存在，因此用普通 DTO 在 setter 中记录
 * statusPresent。</p>
 */
public class UpdateDeliveryRequest {

    /** 编辑目标记录的主键，必须属于当前登录用户。 */
    @NotNull(message = "投递记录ID不能为空")
    public Long id;

    /** 更新后的公司名称，不能为空。 */
    @NotBlank(message = "公司名称不能为空")
    @Size(max = 100, message = "公司名称不能超过100字")
    public String company;

    /** 更新后的岗位名称，不能为空。 */
    @NotBlank(message = "岗位名称不能为空")
    @Size(max = 100, message = "岗位名称不能超过100字")
    public String position;

    /** 原始 JD；允许清空，空值与未传字段由服务层分别处理。 */
    @Size(max = 8000, message = "JD不能超过8000字")
    public String jdRaw;

    /** 实际投递日期，不能为空。 */
    @NotNull(message = "投递日期不能为空")
    public LocalDate deliveryDate;

    /** 目标状态；未出现与显式传 null 具有不同语义。 */
    public String status;

    /** 笔试时间；未传表示保持原值，显式 null 表示清空。 */
    public LocalDateTime examTime;

    /** 面试时间；未传表示保持原值，显式 null 表示清空。 */
    public LocalDateTime interviewTime;

    /** 从 JD 提取或人工填写的技能要求。 */
    @Size(max = 500, message = "技能要求不能超过500字")
    public String skillReq;

    /** 投递截止日期；未传表示保持原值，显式 null 表示清空。 */
    public LocalDate deadline;

    /** 备注信息；允许清空。 */
    @Size(max = 500, message = "备注不能超过500字")
    public String remark;

    /**
     * 标记 JSON 中是否真的出现了 status 键。
     *
     * <p>Jackson 只在 setter 被调用时置 true，因此可以区分“字段缺失”和
     * “字段存在但值为 null”，后者按清空/重置处理。</p>
     */
    @JsonIgnore
    private boolean statusPresent;

    /**
     * 接收 status 并记录字段出现事实。
     *
     * @param status JSON 中的状态值，可为 null
     */
    @JsonSetter("status")
    public void setStatus(String status) {
        this.status = status;
        this.statusPresent = true;
    }

    /**
     * 保留 record 风格访问器，Service 层无需为了 DTO 改造无条件扩散。
     */
    public Long id() {
        return id;
    }

    /** @return 公司名称 */
    public String company() {
        return company;
    }

    /** @return 岗位名称 */
    public String position() {
        return position;
    }

    /** @return 原始 JD 文本 */
    public String jdRaw() {
        return jdRaw;
    }

    /** @return 投递日期 */
    public LocalDate deliveryDate() {
        return deliveryDate;
    }

    /** @return 目标状态 */
    public String status() {
        return status;
    }

    /** @return 笔试时间 */
    public LocalDateTime examTime() {
        return examTime;
    }

    /** @return 面试时间 */
    public LocalDateTime interviewTime() {
        return interviewTime;
    }

    /** @return 技能要求 */
    public String skillReq() {
        return skillReq;
    }

    /** @return 投递截止日期 */
    public LocalDate deadline() {
        return deadline;
    }

    /** @return 备注 */
    public String remark() {
        return remark;
    }

    /** @return JSON 中是否显式出现 status 字段 */
    public boolean statusPresent() {
        return statusPresent;
    }
}
