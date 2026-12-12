package com.qznu.jobhelper.task.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qznu.jobhelper.task.entity.AiCallLog;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * AI 调用日志数据访问。
 */
@Mapper
public interface AiCallLogMapper extends BaseMapper<AiCallLog> {

    /**
     * 按保留期分批删除 AI 调用日志。
     *
     * <p>MySQL 单表 DELETE 支持 ORDER BY + LIMIT，配合外层循环可以避免一次
     * 删除过多行造成长事务和主从延迟。</p>
     */
    @Delete("""
            DELETE FROM ai_call_log
            WHERE created_at < #{cutoff}
            ORDER BY id
            LIMIT #{limit}
            """)
    int deleteBefore(@Param("cutoff") java.time.LocalDateTime cutoff,
                     @Param("limit") int limit);
}
