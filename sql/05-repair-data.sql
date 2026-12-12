-- =====================================================================
-- AI 求职助手 · 05-repair-data.sql
-- 用途：修复历史测试/注销留下的数据残留，并把演示配额校正到 50
-- 可重复执行：是
-- 执行顺序：在 02-create-tables.sql、03-init-data.sql 之后执行
-- 安全边界：
--   1. 只清理 deleted=1 的已注销用户业务数据；
--   2. 不删除 user、system_log、system_config；
--   3. 未完成退款的 ai_task 保留，避免丢失补偿依据；
--   4. 物理上传文件需要按 SELECT 结果人工/脚本删除，本文不执行 OS 删除。
-- =====================================================================

USE `ai_jobs`;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1) 演示配额基线统一为 50
-- ---------------------------------------------------------------------
UPDATE `system_config`
SET `config_value` = '50',
    `updated_at` = NOW()
WHERE `config_key` = 'quota.daily.default';

-- 兼容 system_config 缺行的情况；已有行不会被覆盖成默认值以外的内容。
INSERT INTO `system_config` (`config_key`, `config_value`, `remark`)
SELECT 'quota.daily.default', '50', '每用户每日 AI 配额默认值'
WHERE NOT EXISTS (
    SELECT 1 FROM `system_config` WHERE `config_key` = 'quota.daily.default'
);

-- ---------------------------------------------------------------------
-- 2) 清理已注销用户的业务数据
--    顺序：面试 -> 投递 -> 岗位 -> 能力 -> 简历
-- ---------------------------------------------------------------------
DELETE FROM `mock_interview_record`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

DELETE FROM `delivery_record`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

DELETE FROM `job_target`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

DELETE FROM `ability_entry`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

-- 先输出待删除的物理文件路径，再删除数据库行；否则行删掉后就无法定位文件。
SELECT 'file_to_delete' AS check_item, `id` AS resume_id, `file_path`
FROM `user_resume`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1)
  AND `file_path` IS NOT NULL;

DELETE FROM `user_resume`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

-- 只删除已经成功或已确认退款的终态任务；未结算任务保留给补偿扫描。
DELETE FROM `ai_task`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1)
  AND (
      `status` = 'SUCCESS'
      OR `quota_state` = 'refunded'
      OR (`status` = 'FAIL' AND `refunded` = 1)
  );

-- 诊断元数据脱敏保留，不删除 system_log。
UPDATE `resume_diagnose_record`
SET `user_id` = NULL,
    `username_snapshot` = '已注销',
    `resume_id` = NULL,
    `job_target_id` = NULL,
    `delivery_id` = NULL,
    `task_id` = NULL,
    `report_json` = NULL
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

-- AI 调用日志保留统计价值，但去除用户标识。
UPDATE `ai_call_log`
SET `user_id` = NULL
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

-- ---------------------------------------------------------------------
-- 3) 修复后自检
-- ---------------------------------------------------------------------
SELECT 'quota.daily.default' AS check_item,
       `config_value` AS actual,
       '50' AS expected
FROM `system_config`
WHERE `config_key` = 'quota.daily.default';

SELECT 'deleted_user_job_target' AS check_item, COUNT(*) AS actual, 0 AS expected
FROM `job_target`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

SELECT 'deleted_user_delivery' AS check_item, COUNT(*) AS actual, 0 AS expected
FROM `delivery_record`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

SELECT 'deleted_user_ability' AS check_item, COUNT(*) AS actual, 0 AS expected
FROM `ability_entry`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

SELECT 'deleted_user_resume' AS check_item, COUNT(*) AS actual, 0 AS expected
FROM `user_resume`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1);

SELECT 'unsettled_deleted_user_task' AS check_item, COUNT(*) AS actual, 0 AS expected
FROM `ai_task`
WHERE `user_id` IN (SELECT `id` FROM `user` WHERE `deleted` = 1)
  AND `status` <> 'SUCCESS'
  AND (`quota_state` IS NULL OR `quota_state` = 'charged')
  AND `refunded` = 0;

-- 物理文件路径已在删除 user_resume 之前输出；请按结果到 file.upload-dir 下删除。
