package com.qznu.jobhelper.support.log.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qznu.jobhelper.support.log.entity.SystemLog;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 系统审计日志数据访问。
 */
@Mapper
public interface SystemLogMapper extends BaseMapper<SystemLog> {

    /** 按保留期分批删除审计日志，避免一次删除过多行。 */
    @Delete("""
            DELETE FROM system_log
            WHERE created_at < #{cutoff}
            ORDER BY id
            LIMIT #{limit}
            """)
    int deleteBefore(@Param("cutoff") java.time.LocalDateTime cutoff,
                     @Param("limit") int limit);
}
