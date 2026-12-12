package com.qznu.jobhelper.delivery.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qznu.jobhelper.delivery.entity.JobTarget;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 岗位目标数据访问。
 */
@Mapper
public interface JobTargetMapper extends BaseMapper<JobTarget> {

    /**
     * 岗位目标没有逻辑删除字段，注销时直接物理删除。
     */
    @Delete("DELETE FROM job_target WHERE user_id = #{userId}")
    int physicalDeleteByUserId(@Param("userId") Long userId);
}
