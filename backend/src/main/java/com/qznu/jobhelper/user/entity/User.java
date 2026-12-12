package com.qznu.jobhelper.user.entity;

/**
 * 用户账号实体。
 *
 * <p>password 始终保存 BCrypt 密文，任何接口都不得直接返回 User 对象。</p>
 */

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("user")
@Getter
@Setter
public class User {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 登录名，全局唯一，注销后也不可复用。 */
    private String username;
    /** BCrypt 密文，绝不能写入日志或接口响应。 */
    private String password;
    /** 前端展示昵称。 */
    private String nickname;
    /** 联系邮箱，可为空。 */
    private String email;
    /** 角色：user 或 admin，每次请求以数据库值为准。 */
    private String role;
    /** 账号状态：1 正常，0 禁用。 */
    private Integer status;
    /** 个人每日 AI 配额覆盖值，null 表示使用系统默认值。 */
    private Integer quotaOverride;
    /** 配额计数代次，用于隔离不同计数空间和历史退款。 */
    private Long quotaGeneration;
    /** 单用户每日外部 AI 尝试上限覆盖值。 */
    private Integer aiCallLimitOverride;
    /** 最近一次成功登录时间。 */
    private LocalDateTime lastLoginAt;

    /** 逻辑删除标记：0 正常，1 已注销。 */
    @TableLogic
    private Integer deleted;
    /** 注销时间。 */
    private LocalDateTime deletedAt;
    /** 注册时间。 */
    private LocalDateTime createdAt;
    /** 最近更新时间。 */
    private LocalDateTime updatedAt;
}
