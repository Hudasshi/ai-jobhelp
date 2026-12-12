package com.qznu.jobhelper.interview.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qznu.jobhelper.interview.entity.MockInterviewRecord;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 模拟面试数据访问。
 */
@Mapper
public interface MockInterviewRecordMapper extends BaseMapper<MockInterviewRecord> {

    /** 账号注销时物理删除该用户全部模拟面试记录。 */
    @Delete("DELETE FROM mock_interview_record WHERE user_id = #{userId}")
    int physicalDeleteByUserId(@Param("userId") Long userId);

    /**
     * 180 天清理只清正文列，保留面试元数据、进度和归档状态。
     * 详情接口据此返回 contentExpired=true。
     */
    @Update("""
            UPDATE mock_interview_record
            SET questions_json = NULL,
                answers_json = NULL,
                feedback_json = NULL,
                request_log_json = NULL,
                review_text = NULL
            WHERE created_at < #{cutoff}
              AND (questions_json IS NOT NULL
                   OR answers_json IS NOT NULL
                   OR feedback_json IS NOT NULL
                   OR request_log_json IS NOT NULL
                   OR review_text IS NOT NULL)
            ORDER BY id
            LIMIT #{limit}
            """)
    int clearContentBefore(@Param("cutoff") java.time.LocalDateTime cutoff,
                           @Param("limit") int limit);
}
