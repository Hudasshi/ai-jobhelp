package com.qznu.jobhelper.support.config.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qznu.jobhelper.support.config.entity.SystemConfig;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

/**
 * 系统配置数据访问。
 */
@Mapper
public interface SystemConfigMapper extends BaseMapper<SystemConfig> {

    /**
     * 按 config_key 唯一键插入或更新配置，避免并发保存产生重复键。
     */
    @Insert("""
            INSERT INTO system_config (config_key, config_value, remark)
            VALUES (#{configKey}, #{configValue}, #{remark})
            ON DUPLICATE KEY UPDATE
                config_value = VALUES(config_value),
                remark = VALUES(remark),
                updated_at = NOW()
            """)
    int upsert(SystemConfig config);

    /** 单键更新，主要供配置初始化或运维脚本调用。 */
    @Update("""
            UPDATE system_config
            SET config_value = #{value}, updated_at = NOW()
            WHERE config_key = #{key}
            """)
    int updateValue(String key, String value);
}
