package com.qznu.jobhelper.resume.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qznu.jobhelper.resume.entity.UserResume;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 简历版本数据访问。
 */
@Mapper
public interface UserResumeMapper extends BaseMapper<UserResume> {

    /**
     * 绕过逻辑删除过滤读取原始版本行，用于实现重复删除 no-op。
     */
    @Select("""
            SELECT *
            FROM user_resume
            WHERE id = #{id}
            LIMIT 1
            """)
    UserResume selectAnyById(@Param("id") Long id);

    /**
     * 注销前先取出文件相对路径，数据库事务提交后再删除磁盘文件。
     */
    @Select("""
            SELECT file_path
            FROM user_resume
            WHERE user_id = #{userId}
              AND file_path IS NOT NULL
              AND file_path <> ''
            """)
    List<String> selectFilePathsByUserId(@Param("userId") Long userId);

    /**
     * 孤儿文件扫描使用：读取所有仍被数据库引用的路径（包括逻辑删除版本）。
     * 只有完全没有引用的物理文件才允许在 24 小时宽限后删除。
     */
    @Select("""
            SELECT file_path
            FROM user_resume
            WHERE file_path IS NOT NULL
              AND file_path <> ''
            """)
    List<String> selectAllFilePaths();

    /** 账号注销时物理删除该用户全部简历版本。 */
    @Delete("DELETE FROM user_resume WHERE user_id = #{userId}")
    int physicalDeleteByUserId(@Param("userId") Long userId);

    /**
     * 文件保留期清理任务使用：只清空文件路径，保留简历版本正文。
     */
    @Select("""
            SELECT id, file_path
            FROM user_resume
            WHERE file_path IS NOT NULL
              AND file_path <> ''
              AND updated_at < #{cutoff}
            ORDER BY id
            LIMIT #{limit}
            """)
    List<UserResume> selectFileCleanCandidates(@Param("cutoff") java.time.LocalDateTime cutoff,
                                                @Param("limit") int limit);

    /**
     * 条件清空文件路径。带上原路径和更新时间，避免清理任务覆盖并发更新。
     */
    @org.apache.ibatis.annotations.Update("""
            UPDATE user_resume
            SET file_path = NULL, updated_at = NOW()
            WHERE id = #{id}
              AND file_path = #{filePath}
              AND updated_at < #{cutoff}
            """)
    int clearFilePath(@Param("id") Long id,
                      @Param("filePath") String filePath,
                      @Param("cutoff") java.time.LocalDateTime cutoff);
}
