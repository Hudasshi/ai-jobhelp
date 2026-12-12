package com.qznu.jobhelper.interview.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 模拟面试记录。
 *
 * <p>questionsJson/answersJson/feedbackJson 分开保存，便于断点续答；
 * requestLogJson 用来实现同一 requestId 的点评幂等回放。</p>
 */
@Getter
@Setter
@TableName("mock_interview_record")
public class MockInterviewRecord {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 所属用户。 */
    private Long userId;
    /** 关联投递记录。 */
    private Long deliveryId;
    /** 关联岗位目标。 */
    private Long jobTargetId;
    /** 面试题目 JSON。 */
    private String questionsJson;
    /** 逐题答案 JSON。 */
    private String answersJson;
    /** 逐题点评 JSON。 */
    private String feedbackJson;
    /** 点评请求幂等日志 JSON。 */
    private String requestLogJson;
    /** 当前作答进度下标。 */
    private Integer progressIndex;
    /** 服务端生成的复盘总结。 */
    private String reviewText;
    /** 是否归档：1 是，0 否。 */
    private Integer archived;
    /** 归档时间。 */
    private LocalDateTime archiveTime;
    /** created/answering/reviewed/archived。 */
    private String status;
    /** 创建时间。 */
    private LocalDateTime createdAt;
    /** 最近更新时间。 */
    private LocalDateTime updatedAt;
}
