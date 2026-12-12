package com.qznu.jobhelper.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.qznu.jobhelper.user.entity.User;
import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;

@Mapper
public interface UserMapper extends BaseMapper<User> {

    /**
     * 注册查重必须包含已注销用户，因为唯一键覆盖历史行，注销后用户名不可复用。
     */
    @Select("""
            SELECT COUNT(*)
            FROM `user`
            WHERE username = #{username}
            """)
    long countByUsernameIncludingDeleted(@Param("username") String username);

    /**
     * 管理端审计口径需要读取已注销行，因此不能使用会附加 deleted=0 的 BaseMapper。
     */
    @Select("""
            SELECT id, username, password, nickname, email, role, status,
                   quota_override, quota_generation, ai_call_limit_override,
                   last_login_at, deleted, deleted_at, created_at, updated_at
            FROM `user`
            WHERE id = #{id}
            LIMIT 1
            """)
    User selectAnyById(@Param("id") Long id);

    /**
     * 注销时锁住用户行，阻止并发登录、改密和异步任务结算。
     *
     * <p>该方法故意绕过 @TableLogic：已注销行也必须能被锁住并识别，
     * 这样重复注销才能稳定返回 403，而不是被误判成“用户不存在”。</p>
     */
    @Select("""
            SELECT id, username, password, nickname, email, role, status,
                   quota_override, quota_generation, ai_call_limit_override,
                   last_login_at, deleted, deleted_at, created_at, updated_at
            FROM `user`
            WHERE id = #{id}
            FOR UPDATE
            """)
    User selectByIdForUpdate(@Param("id") Long id);

    /**
     * 异步任务提交时读取用户并持有共享锁。
     *
     * <p>MySQL 5.7 使用 LOCK IN SHARE MODE。它与注销的 FOR UPDATE 互斥：
     * 注销事务拿到排他锁后，新任务提交会等待并在提交后发现 deleted=1 而失败；
     * 任务提交事务未结束时，注销也不会越过它删除用户数据。</p>
     */
    @Select("""
            SELECT id, username, password, nickname, email, role, status,
                   quota_override, quota_generation, ai_call_limit_override,
                   last_login_at, deleted, deleted_at, created_at, updated_at
            FROM `user`
            WHERE id = #{id}
            LOCK IN SHARE MODE
            """)
    User selectByIdForShare(@Param("id") Long id);

    /** 管理端统计包含已注销账号在内的用户总数。 */
    @Select("SELECT COUNT(*) FROM `user`")
    long countAllIncludingDeleted();

    /**
     * 登录查询绕过 @TableLogic，以便明确区分“不存在”和“已注销”。
     */
    @Select("""
            SELECT id, username, password, nickname, email, role, status,
                   quota_override, quota_generation, ai_call_limit_override,
                   last_login_at, deleted, deleted_at, created_at, updated_at
            FROM `user`
            WHERE username = #{username}
            LIMIT 1
            """)
    User selectByUsernameIncludingDeleted(@Param("username") String username);

    /** 登录成功后更新时间；条件保证禁用或注销账号不会被更新。 */
    @Update("""
            UPDATE `user`
            SET last_login_at = #{at}, updated_at = #{at}
            WHERE id = #{id} AND status = 1 AND deleted = 0
            """)
    int updateLastLoginAt(@Param("id") Long id, @Param("at") LocalDateTime at);

    /** 修改密码，条件保证只有正常未注销账号可以写入。 */
    @Update("""
            UPDATE `user`
            SET password = #{password}, updated_at = #{at}
            WHERE id = #{id} AND status = 1 AND deleted = 0
            """)
    int updatePassword(@Param("id") Long id,
                       @Param("password") String password,
                       @Param("at") LocalDateTime at);

    /** 管理端启用/禁用账号。status=1 正常，status=0 禁用。 */
    @Update("""
            UPDATE `user`
            SET status = #{status}, updated_at = #{at}
            WHERE id = #{id} AND deleted = 0
            """)
    int updateStatus(@Param("id") Long id,
                     @Param("status") Integer status,
                     @Param("at") LocalDateTime at);

    /**
     * 调整个人每日配额覆盖值。
     *
     * <p>只修改 quota_override，不递增 quota_generation，也不清空当天计数。
     * 这样管理员改上限不会重置用户已经消耗的次数。</p>
     */
    @Update("""
            UPDATE `user`
            SET quota_override = #{override},
                updated_at = #{at}
            WHERE id = #{id} AND deleted = 0
            """)
    int updateQuotaOverride(@Param("id") Long id,
                            @Param("override") Integer override,
                            @Param("at") LocalDateTime at);

    /** 逻辑注销账号；业务数据清理由 AccountPurgeService 在同一事务中完成。 */
    @Update("""
            UPDATE `user`
            SET deleted = 1, deleted_at = #{at}, updated_at = #{at}
            WHERE id = #{id} AND deleted = 0
            """)
    int markDeleted(@Param("id") Long id, @Param("at") LocalDateTime at);
}
