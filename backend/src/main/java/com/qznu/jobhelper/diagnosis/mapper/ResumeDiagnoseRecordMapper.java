package com.qznu.jobhelper.diagnosis.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qznu.jobhelper.diagnosis.entity.ResumeDiagnoseRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 诊断记录数据访问。
 */
@Mapper
public interface ResumeDiagnoseRecordMapper extends BaseMapper<ResumeDiagnoseRecord> {

    /**
     * 清理超过保留期的诊断正文，保留评分、状态、时间和用户快照等元数据。
     */
    @Update("""
            UPDATE resume_diagnose_record
            SET report_json = NULL
            WHERE created_at < #{cutoff}
              AND report_json IS NOT NULL
            ORDER BY id
            LIMIT #{limit}
            """)
    int clearReportBefore(@Param("cutoff") java.time.LocalDateTime cutoff,
                          @Param("limit") int limit);
}
