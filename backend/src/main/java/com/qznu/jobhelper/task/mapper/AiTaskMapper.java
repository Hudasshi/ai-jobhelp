package com.qznu.jobhelper.task.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qznu.jobhelper.task.entity.AiTask;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * AI 任务数据访问。
 */
@Mapper
public interface AiTaskMapper extends BaseMapper<AiTask> {

    /**
     * 工作台通知只取最近任务元数据，不返回任务正文。
     */
    @Select("""
            SELECT id, user_id, task_type, biz_id, status, progress, fail_reason,
                   result_ref, NULL AS result_json, NULL AS input_snapshot,
                   quota_date, quota_generation, quota_state, refunded, read_flag,
                   created_at, started_at, finished_at, timeout_at
            FROM ai_task
            WHERE user_id = #{userId}
            ORDER BY created_at DESC
            LIMIT #{limit}
            """)
    List<AiTask> selectRecentNotices(@Param("userId") Long userId, @Param("limit") int limit);

    /**
     * 注销事务先锁住该用户全部任务，防止 Worker 在删除过程中写回结果。
     */
    @Select("""
            SELECT *
            FROM ai_task
            WHERE user_id = #{userId}
            ORDER BY id
            FOR UPDATE
            """)
    List<AiTask> selectByUserIdForUpdate(@Param("userId") Long userId);

    /** 账号注销时物理删除该用户全部 AI 任务。 */
    @Delete("DELETE FROM ai_task WHERE user_id = #{userId}")
    int physicalDeleteByUserId(@Param("userId") Long userId);

    /**
     * 超时扫描候选：只查非终态且已经超过 timeout_at 的任务。
     */
    @Select("""
            SELECT *
            FROM ai_task
            WHERE status IN ('QUEUED', 'RUNNING')
              AND timeout_at < #{now}
            ORDER BY id
            LIMIT #{limit}
            """)
    List<AiTask> selectTimedOut(@Param("now") java.time.LocalDateTime now,
                                @Param("limit") int limit);

    /**
     * 失败但尚未完成退款的补偿候选。
     */
    @Select("""
            SELECT *
            FROM ai_task
            WHERE status = 'FAIL'
              AND refunded = 0
            ORDER BY id
            LIMIT #{limit}
            """)
    List<AiTask> selectRefundPending(@Param("limit") int limit);

    /**
     * 180 天清理候选：只清理已经成功或确认退款的终态任务正文。
     */
    @Select("""
            SELECT id
            FROM ai_task
            WHERE created_at < #{cutoff}
              AND (
                    status = 'SUCCESS'
                    OR (status = 'FAIL' AND quota_state = 'refunded')
                  )
              AND (input_snapshot IS NOT NULL OR result_json IS NOT NULL)
            ORDER BY id
            LIMIT #{limit}
            """)
    List<Long> selectContentCleanCandidates(@Param("cutoff") java.time.LocalDateTime cutoff,
                                            @Param("limit") int limit);

    /** 只清空任务正文快照，保留任务状态和业务关联元数据。 */
    @org.apache.ibatis.annotations.Update("""
            UPDATE ai_task
            SET input_snapshot = NULL, result_json = NULL
            WHERE id = #{id}
            """)
    int clearContent(@Param("id") Long id);
}
