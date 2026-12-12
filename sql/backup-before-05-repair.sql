-- MySQL dump 10.13  Distrib 5.7.16, for Win64 (x86_64)
--
-- Host: localhost    Database: ai_jobs
-- ------------------------------------------------------
-- Server version	5.7.16-log

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!40101 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Current Database: `ai_jobs`
--

CREATE DATABASE /*!32312 IF NOT EXISTS*/ `ai_jobs` /*!40100 DEFAULT CHARACTER SET utf8mb4 */;

USE `ai_jobs`;

--
-- Table structure for table `ability_entry`
--

DROP TABLE IF EXISTS `ability_entry`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `ability_entry` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '能力条目主键',
  `user_id` bigint(20) NOT NULL COMMENT '归属用户 ID（逻辑外键 → user.id）；所有查询强制附加此条件',
  `entry_type` varchar(20) NOT NULL COMMENT '条目类型：education/internship/project/skill/certificate/other（6 类，见 FR-10 字段契约）',
  `title` varchar(500) NOT NULL COMMENT '条目标题（≤500 字，超长按句截断）',
  `detail_json` text COMMENT '类型明细 JSON（键名按 entry_type 对应 FR-10 字段契约；描述类字段 ≤2000 字）',
  `source` varchar(10) NOT NULL DEFAULT 'manual' COMMENT '来源：manual=手工录入，ai=AI 解析（创建后不可变）',
  `status` varchar(20) NOT NULL DEFAULT 'pending' COMMENT '状态：pending=待确认，confirmed=已确认（单向，拒绝即逻辑删除；手工新增直接 confirmed）',
  `enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '启用标记：1=启用，0=停用（与 status 正交；仅 confirmed 可切换；停用不回溯已生成版本）',
  `sort_no` int(11) NOT NULL DEFAULT '0' COMMENT '排序号（升序，决定简历合成与 AI 上下文组装顺序）',
  `source_resume_id` bigint(20) DEFAULT NULL COMMENT '解析来源简历版本 ID（逻辑外键 → user_resume.id；源版本被删后置 NULL，前端显示"原稿已删除"）',
  `deleted` tinyint(1) NOT NULL DEFAULT '0' COMMENT '逻辑删除：0=正常，1=已删除（拒绝待确认条目=逻辑删除）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_ability_entry_user_type_status` (`user_id`,`entry_type`,`status`),
  KEY `idx_ability_entry_user_status` (`user_id`,`status`),
  KEY `idx_ability_entry_source_resume` (`source_resume_id`)
) ENGINE=InnoDB AUTO_INCREMENT=32 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='能力库条目表（事实域，M2 唯一写入）：简历合成的唯一事实源，含待确认闸门';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ability_entry`
--

LOCK TABLES `ability_entry` WRITE;
/*!40000 ALTER TABLE `ability_entry` DISABLE KEYS */;
INSERT INTO `ability_entry` VALUES (1,3,'internship','腾讯科技 · 后端开发实习生','{\"company\":\"腾讯科技\",\"role\":\"后端开发实习生\",\"tech\":\"Java,Spring Boot,MySQL\",\"period\":\"2022.07-2022.12\",\"description\":\"参与游戏运营后台的接口开发，负责活动配置与数据导出模块，日均调用量 200 万。\",\"result\":\"独立完成 3 个模块上线，导出任务耗时从 42s 优化到 6s。\"}','manual','confirmed',1,1,NULL,0,'2026-10-12 10:20:00','2026-10-12 10:20:00'),(2,2,'education','华中科技大学 · 计算机科学与技术 · 本科','{\"school\":\"华中科技大学\",\"major\":\"计算机科学与技术\",\"degree\":\"本科\",\"period\":\"2019.09-2023.06\",\"gpa\":\"3.6/4.0\"}','manual','confirmed',1,1,NULL,0,'2026-10-05 15:00:00','2026-10-05 15:00:00'),(3,2,'internship','字节跳动 · 后端开发实习生','{\"company\":\"字节跳动\",\"role\":\"后端开发实习生\",\"tech\":\"Go,MySQL,Redis,Kafka\",\"period\":\"2022.09-2023.03\",\"description\":\"参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\",\"result\":\"重复下单率由 0.8% 降至 0.1%，补齐 27 个核心接口的幂等测试。\"}','ai','confirmed',1,2,1,0,'2026-10-20 11:05:00','2026-10-20 11:05:00'),(4,2,'internship','武汉光谷创业公司 · Java 开发实习生','{\"company\":\"武汉光谷某创业公司\",\"role\":\"Java 开发实习生\",\"tech\":\"Java,Spring Boot,MyBatis\",\"period\":\"2021.07-2021.09\",\"description\":\"负责 SaaS 后台的权限与日志模块，完成 RBAC 表结构设计与接口开发。\",\"result\":\"权限模块覆盖 12 个菜单，缺陷率低于团队均值。\"}','ai','confirmed',1,3,1,0,'2026-10-20 11:05:00','2026-10-20 11:05:00'),(5,2,'project','校园二手交易平台','{\"name\":\"校园二手交易平台\",\"role\":\"后端负责人\",\"tech\":\"Spring Boot,MySQL,Redis\",\"period\":\"2022.03-2022.06\",\"description\":\"设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\",\"result\":\"日均订单 300+，接口平均响应 80ms，支撑 5000 注册用户。\"}','manual','confirmed',1,4,NULL,0,'2026-10-06 09:30:00','2026-10-06 09:30:00'),(6,2,'project','分布式任务调度系统','{\"name\":\"分布式任务调度系统\",\"role\":\"核心开发\",\"tech\":\"Java,Netty,ZooKeeper\",\"period\":\"2021.10-2022.01\",\"description\":\"实现基于 Netty 的 RPC 通信与基于 ZooKeeper 的选主和任务分片。\",\"result\":\"单集群 200 个执行器，任务调度延迟 P99 小于 200ms。\"}','manual','confirmed',1,5,NULL,0,'2026-10-06 09:40:00','2026-10-06 09:40:00'),(7,2,'project','高并发秒杀系统','{\"name\":\"高并发秒杀系统\",\"role\":\"后端开发\",\"tech\":\"Spring Boot,Redis,RabbitMQ\",\"period\":\"2023.01-2023.04\",\"description\":\"完成库存预热、令牌桶限流、异步下单与订单状态补偿。\",\"result\":\"压测峰值 1.2 万 QPS，超卖 0 单。\"}','ai','confirmed',1,6,1,0,'2026-10-20 11:05:00','2026-10-20 11:05:00'),(8,2,'project','AI 求职助手（毕业设计）','{\"name\":\"AI 求职助手\",\"role\":\"独立开发\",\"tech\":\"Spring Boot,MyBatis-Plus,Vue,DeepSeek\",\"period\":\"2023.09-2024.05\",\"description\":\"实现能力库、简历合成、AI 诊断、模拟面试与投递看板五大模块。\",\"result\":\"5 大模块 38 个功能点，AI 调用成功率 98.6%，平均耗时 4.2s。\"}','manual','confirmed',1,7,NULL,0,'2026-10-25 16:20:00','2026-10-25 16:20:00'),(9,2,'skill','Java','{\"level\":\"熟练\",\"years\":3}','manual','confirmed',1,8,NULL,0,'2026-10-05 15:10:00','2026-10-05 15:10:00'),(10,2,'skill','MySQL','{\"level\":\"熟悉\",\"years\":2}','manual','confirmed',1,9,NULL,0,'2026-10-05 15:12:00','2026-10-05 15:12:00'),(11,2,'certificate','软件设计师（中级）','{\"level\":\"国家级中级\",\"date\":\"2022.05\"}','manual','confirmed',1,10,NULL,0,'2026-10-05 15:15:00','2026-10-05 15:15:00'),(12,2,'certificate','大学英语六级','{\"level\":\"CET-6 512 分\",\"date\":\"2021.12\"}','manual','confirmed',1,11,NULL,0,'2026-10-05 15:16:00','2026-10-05 15:16:00'),(13,2,'other','开源贡献：Apache 某组件文档修订','{\"description\":\"为 Apache 某中间件提交 3 个文档 PR 与 1 个单测修复 PR，均已合入主干。\"}','ai','pending',1,12,1,0,'2026-11-08 21:10:00','2026-11-08 21:10:00'),(14,4,'project','招聘数据平台 · 后端核心开发','{\"name\":\"招聘数据平台\",\"role\":\"后端负责人\",\"tech\":\"Spring Boot、MySQL、Redis\",\"period\":\"2026.01-2026.06\",\"description\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\",\"result\":\"核心接口 P95 从 480ms 降至 180ms。\"}','manual','confirmed',1,1,NULL,1,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(15,4,'skill','Java 后端开发','{\"level\":\"熟练\",\"years\":3}','manual','confirmed',1,2,NULL,1,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(16,4,'other','联调待删除条目','{\"description\":\"删除幂等测试。\"}','manual','confirmed',1,3,NULL,1,'2026-11-08 16:22:21','2026-11-08 16:22:20'),(17,4,'education','教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8','{\"description\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\",\"sourceText\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\"}','ai','confirmed',1,3,5,1,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(18,4,'project','项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS','{\"description\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\",\"sourceText\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\"}','ai','confirmed',1,4,5,1,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(19,4,'skill','技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker','{\"description\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\",\"sourceText\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\"}','ai','confirmed',1,5,5,1,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(20,5,'project','招聘数据平台 · 后端核心开发','{\"name\":\"招聘数据平台\",\"role\":\"后端负责人\",\"tech\":\"Spring Boot、MySQL、Redis\",\"period\":\"2026.01-2026.06\",\"description\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\",\"result\":\"核心接口 P95 从 480ms 降至 180ms。\"}','manual','confirmed',1,1,NULL,1,'2026-11-08 16:28:12','2026-11-08 16:28:13'),(21,5,'skill','Java 后端开发','{\"level\":\"熟练\",\"years\":3}','manual','confirmed',1,2,NULL,1,'2026-11-08 16:28:12','2026-11-08 16:28:13'),(22,5,'other','联调待删除条目','{\"description\":\"删除幂等测试。\"}','manual','confirmed',1,3,NULL,1,'2026-11-08 16:28:12','2026-11-08 16:28:12'),(23,5,'education','教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8','{\"description\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\",\"sourceText\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\"}','ai','confirmed',1,3,10,1,'2026-11-08 16:28:12','2026-11-08 16:28:13'),(24,5,'project','项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS','{\"description\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\",\"sourceText\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\"}','ai','confirmed',1,4,10,1,'2026-11-08 16:28:12','2026-11-08 16:28:13'),(25,5,'skill','技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker','{\"description\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\",\"sourceText\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\"}','ai','confirmed',1,5,10,1,'2026-11-08 16:28:12','2026-11-08 16:28:13'),(26,6,'project','招聘数据平台 · 后端核心开发','{\"name\":\"招聘数据平台\",\"role\":\"后端负责人\",\"tech\":\"Spring Boot、MySQL、Redis\",\"period\":\"2026.01-2026.06\",\"description\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\",\"result\":\"核心接口 P95 从 480ms 降至 180ms。\"}','manual','confirmed',1,1,NULL,1,'2026-11-08 16:30:12','2026-11-08 16:30:13'),(27,6,'skill','Java 后端开发','{\"level\":\"熟练\",\"years\":3}','manual','confirmed',1,2,NULL,1,'2026-11-08 16:30:12','2026-11-08 16:30:13'),(28,6,'other','联调待删除条目','{\"description\":\"删除幂等测试。\"}','manual','confirmed',1,3,NULL,1,'2026-11-08 16:30:12','2026-11-08 16:30:11'),(29,6,'education','教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8','{\"sourceText\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\",\"description\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\"}','ai','confirmed',1,3,15,1,'2026-11-08 16:30:12','2026-11-08 16:30:13'),(30,6,'project','项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS','{\"sourceText\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\",\"description\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\"}','ai','confirmed',1,4,15,1,'2026-11-08 16:30:12','2026-11-08 16:30:13'),(31,6,'skill','技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker','{\"sourceText\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\",\"description\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\"}','ai','confirmed',1,5,15,1,'2026-11-08 16:30:12','2026-11-08 16:30:13');
/*!40000 ALTER TABLE `ability_entry` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `ai_call_log`
--

DROP TABLE IF EXISTS `ai_call_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `ai_call_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '调用日志主键',
  `user_id` bigint(20) DEFAULT NULL COMMENT '归属用户 ID；注销时置 NULL（日志行保留，用于平台统计）',
  `scene` varchar(20) NOT NULL COMMENT '调用场景 6 值：resume_parse/resume_generate/diagnose/jd_parse/interview_gen/interview_feedback',
  `model` varchar(50) NOT NULL COMMENT '模型标识（取生效配置 ai.model）',
  `prompt_tokens` int(11) NOT NULL DEFAULT '0' COMMENT '输入 token 数',
  `completion_tokens` int(11) NOT NULL DEFAULT '0' COMMENT '输出 token 数',
  `duration_ms` int(11) NOT NULL DEFAULT '0' COMMENT '调用耗时（毫秒）',
  `status` varchar(20) NOT NULL COMMENT '调用结果：success=成功，fail=失败（小写；降级由 degraded 单独表达，不计入失败率）',
  `degraded` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否降级：1=降级返回（AiResult.DEGRADED），不计入失败率、不退配额',
  `cost_estimate` decimal(10,4) NOT NULL DEFAULT '0.0000' COMMENT '成本估算（元，= 输入token×ai.price.input + 输出token×ai.price.output；decimal 不用 float）',
  `operation_id` varchar(100) DEFAULT NULL COMMENT '配额操作凭证（异步任务=taskId，同步点评=requestId）；与 quota_date/quota_generation 组成退款幂等三元组',
  `quota_date` date DEFAULT NULL COMMENT '扣费日期（Asia/Shanghai 自然日）',
  `quota_generation` bigint(20) DEFAULT NULL COMMENT '扣费时的配额代次快照',
  `quota_state` varchar(20) DEFAULT NULL COMMENT '配额结算状态：charged/settled/refunded（与 ai_task 同义，契约 §3）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '调用时间（统计大屏按此分组）',
  PRIMARY KEY (`id`),
  KEY `idx_ai_call_log_created` (`created_at`),
  KEY `idx_ai_call_log_user_created` (`user_id`,`created_at`),
  KEY `idx_ai_call_log_operation_id` (`operation_id`,`quota_date`,`quota_generation`),
  KEY `idx_ai_call_log_scene_status_created` (`scene`,`status`,`created_at`)
) ENGINE=InnoDB AUTO_INCREMENT=33 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='AI 调用日志表（治理域，M7 唯一写入）：只存元数据，严禁提示词与回答正文（隐私墙）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ai_call_log`
--

LOCK TABLES `ai_call_log` WRITE;
/*!40000 ALTER TABLE `ai_call_log` DISABLE KEYS */;
INSERT INTO `ai_call_log` VALUES (1,2,'resume_parse','deepseek-chat',4200,760,38250,'success',0,0.0057,'1','2026-10-20',0,'settled','2026-10-18 21:24:28'),(2,2,'jd_parse','deepseek-chat',1800,320,6200,'success',0,0.0024,NULL,'2026-11-08',0,'settled','2026-11-01 21:24:28'),(3,2,'resume_generate','deepseek-chat',3600,1250,41080,'success',0,0.0061,'2','2026-11-08',0,'settled','2026-11-01 21:24:28'),(4,2,'diagnose','deepseek-chat',4480,830,44120,'success',1,0.0061,'4','2026-11-09',0,'settled','2026-11-02 21:24:28'),(5,3,'diagnose','deepseek-chat',4100,720,38200,'success',0,0.0055,'3','2026-11-12',0,'settled','2026-11-05 21:24:28'),(6,2,'interview_gen','deepseek-chat',3900,980,52030,'success',0,0.0059,'5','2026-11-11',0,'settled','2026-11-04 21:24:28'),(7,2,'interview_feedback','deepseek-chat',2100,540,12800,'fail',0,0.0032,'fb-demo-3-1723','2026-11-11',0,'refunded','2026-11-04 21:24:28'),(8,NULL,'resume_parse','deepseek-chat',560,0,60000,'fail',0,0.0006,'7','2026-11-12',0,'refunded','2026-11-06 21:24:28'),(9,2,'diagnose','deepseek-chat',179,10,0,'success',0,0.0002,'7','2026-11-08',NULL,'charged','2026-11-08 15:48:56'),(10,NULL,'resume_generate','deepseek-chat',36,8,0,'success',0,0.0001,'8','2026-11-08',NULL,'charged','2026-11-08 16:22:21'),(11,NULL,'resume_parse','deepseek-chat',52,9,0,'success',0,0.0001,'9','2026-11-08',NULL,'charged','2026-11-08 16:22:21'),(12,NULL,'diagnose','deepseek-chat',102,10,0,'success',0,0.0001,'10','2026-11-08',NULL,'charged','2026-11-08 16:22:21'),(13,NULL,'jd_parse','deepseek-chat',51,4,0,'success',0,0.0001,'jd_parse:ea68f457-6913-4303-a41d-e2eac123955f','2026-11-08',NULL,'charged','2026-11-08 16:22:22'),(14,NULL,'interview_gen','deepseek-chat',46,4,0,'success',0,0.0001,'11','2026-11-08',NULL,'charged','2026-11-08 16:22:22'),(15,NULL,'interview_feedback','deepseek-chat',43,4,0,'success',0,0.0001,'interview:2:a41e9277-b680-4018-8759-1660f99cd41a','2026-11-08',NULL,'charged','2026-11-08 16:22:22'),(16,NULL,'resume_generate','deepseek-chat',36,8,0,'success',0,0.0001,'12','2026-11-08',NULL,'charged','2026-11-08 16:28:12'),(17,NULL,'resume_parse','deepseek-chat',52,9,0,'success',0,0.0001,'13','2026-11-08',NULL,'charged','2026-11-08 16:28:12'),(18,NULL,'diagnose','deepseek-chat',102,10,0,'success',0,0.0001,'14','2026-11-08',NULL,'charged','2026-11-08 16:28:13'),(19,NULL,'jd_parse','deepseek-chat',51,4,0,'success',0,0.0001,'jd_parse:fe963b34-3f07-4a40-84e8-783d2359f40f','2026-11-08',NULL,'charged','2026-11-08 16:28:13'),(20,NULL,'interview_gen','deepseek-chat',46,4,0,'success',0,0.0001,'15','2026-11-08',NULL,'charged','2026-11-08 16:28:13'),(21,NULL,'interview_feedback','deepseek-chat',43,4,0,'success',0,0.0001,'interview:3:a4c112f0-e5a6-4a6d-a257-0ec049cc2af3','2026-11-08',NULL,'charged','2026-11-08 16:28:13'),(22,NULL,'resume_generate','deepseek-chat',36,8,0,'success',0,0.0001,'16','2026-11-08',NULL,'charged','2026-11-08 16:30:12'),(23,NULL,'resume_parse','deepseek-chat',52,9,0,'success',0,0.0001,'17','2026-11-08',NULL,'charged','2026-11-08 16:30:12'),(24,NULL,'diagnose','deepseek-chat',102,10,0,'success',0,0.0001,'18','2026-11-08',NULL,'charged','2026-11-08 16:30:12'),(25,NULL,'jd_parse','deepseek-chat',51,4,0,'success',0,0.0001,'jd_parse:96a5ba52-6285-4faf-ab1d-3c0cf40c4282','2026-11-08',NULL,'charged','2026-11-08 16:30:13'),(26,NULL,'interview_gen','deepseek-chat',46,4,0,'success',0,0.0001,'19','2026-11-08',NULL,'charged','2026-11-08 16:30:13'),(27,NULL,'interview_feedback','deepseek-chat',43,4,0,'success',0,0.0001,'interview:4:35356937-99be-4684-b717-c6c36249f86d','2026-11-08',NULL,'charged','2026-11-08 16:30:13'),(28,2,'interview_gen','deepseek-chat',54,4,0,'success',0,0.0001,'20','2026-11-08',NULL,'charged','2026-11-08 16:35:44'),(29,2,'interview_feedback','deepseek-chat',24,4,0,'success',0,0.0000,'interview:5:cc1a6c6a-5cf6-40e2-b7a8-5b34d0e93af5','2026-11-08',NULL,'charged','2026-11-08 16:35:50'),(30,2,'interview_feedback','deepseek-chat',28,4,0,'success',0,0.0000,'interview:5:5d29915b-7eeb-4e13-ad7c-cc6cab101a54','2026-11-08',NULL,'charged','2026-11-08 16:37:01'),(31,2,'resume_generate','deepseek-chat',108,8,0,'success',0,0.0001,'21','2026-11-08',NULL,'charged','2026-11-08 16:39:44'),(32,2,'diagnose','deepseek-chat',503,10,0,'success',0,0.0005,'22','2026-11-08',NULL,'charged','2026-11-08 16:40:29');
/*!40000 ALTER TABLE `ai_call_log` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `ai_task`
--

DROP TABLE IF EXISTS `ai_task`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `ai_task` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '任务主键（同时作为配额 operationId）',
  `user_id` bigint(20) NOT NULL COMMENT '归属用户 ID（逻辑外键 → user.id）',
  `task_type` varchar(20) NOT NULL COMMENT '任务类型 4 值：resume_parse/resume_generate/diagnose/interview_gen（JD 解析与逐题点评为同步调用，不落任务）',
  `biz_id` bigint(20) DEFAULT NULL COMMENT '业务对象 ID：仅 resume_parse→user_resume.id；resume_generate/diagnose/interview_gen 一律 NULL（生成草稿在 result_json，诊断/面试结果在 result_ref）',
  `status` varchar(20) NOT NULL DEFAULT 'QUEUED' COMMENT '状态机：QUEUED→RUNNING→SUCCESS|FAIL，另允许 QUEUED→FAIL；非法流转抛 IllegalStateException',
  `progress` int(11) NOT NULL DEFAULT '0' COMMENT '进度百分比 0~100（仅用于前端进度展示，非状态判据）',
  `fail_reason` varchar(500) DEFAULT NULL COMMENT '失败原因（≤500 字，仅元数据）',
  `result_ref` bigint(20) DEFAULT NULL COMMENT '结果对象 ID（diagnose→resume_diagnose_record.id；interview_gen→mock_interview_record.id）',
  `result_json` mediumtext COMMENT '任务结果 JSON；resume_generate 固定为 {draftTaskId,items[{entryId,order,title,text}],contentMd}；成功满180天置NULL并由API返回resultExpired=true',
  `input_snapshot` mediumtext COMMENT '冻结的业务输入快照：完整 JSON（entryIds、entries[{entryId,title,text,entryType}]、jdText、jobTargetId、focus），Worker 只读本字段、不反查 ability_entry',
  `quota_date` date DEFAULT NULL COMMENT '扣费日期（Asia/Shanghai 自然日），退款幂等三元组之一',
  `quota_generation` bigint(20) DEFAULT NULL COMMENT '扣费时的配额代次（user.quota_generation 快照），退款幂等三元组之一',
  `quota_state` varchar(20) DEFAULT NULL COMMENT '配额结算状态：charged=已扣未结算，settled=成功已结算，refunded=已退还（契约 §3）',
  `refunded` tinyint(1) NOT NULL DEFAULT '0' COMMENT '已退款标记（结果镜像，仅用于展示与补偿扫描，不作原子判据）',
  `read_flag` tinyint(1) NOT NULL DEFAULT '0' COMMENT '通知已读标记：0=未读，1=已读；M7 TaskController 经 TaskReadService 校验本人后写入，M1 仅经 TaskNoticeProvider.recent 查询',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（通知区按此倒序取最近 5 条）',
  `started_at` datetime DEFAULT NULL COMMENT '进入 RUNNING 的时间（执行时写入，非提交时）',
  `finished_at` datetime DEFAULT NULL COMMENT '进入终态的时间（终态事务只写一次）',
  `timeout_at` datetime NOT NULL COMMENT '超时时刻（创建时 = 当前时间 + ai.task.timeout-min 分钟），超时扫描判据',
  PRIMARY KEY (`id`),
  KEY `idx_ai_task_user_type_status_created` (`user_id`,`task_type`,`status`,`created_at`),
  KEY `idx_ai_task_user_created` (`user_id`,`created_at`),
  KEY `idx_ai_task_status_timeout` (`status`,`timeout_at`),
  KEY `idx_ai_task_created` (`created_at`)
) ENGINE=InnoDB AUTO_INCREMENT=23 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='异步任务表（治理域，M7 唯一写入）：四类任务状态机、配额凭证、任务通知复用';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ai_task`
--

LOCK TABLES `ai_task` WRITE;
/*!40000 ALTER TABLE `ai_task` DISABLE KEYS */;
INSERT INTO `ai_task` VALUES (1,2,'resume_parse',1,'SUCCESS',100,NULL,NULL,NULL,'{\"fileName\":\"9f2b1c34-6a1e-4c77-9b0d-2f5e6d1a8c33.pdf\",\"entryCount\":4}','2026-10-20',0,'settled',0,1,'2026-10-20 11:28:04','2026-10-20 11:28:05','2026-10-20 11:28:39','2026-10-20 11:33:04'),(2,2,'resume_generate',NULL,'SUCCESS',100,NULL,NULL,'{\"draftTaskId\":2,\"items\":[{\"entryId\":3,\"order\":1,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路开发，负责订单状态机与幂等改造，重复下单率由 0.8% 降至 0.1%。\"},{\"entryId\":7,\"order\":2,\"title\":\"高并发秒杀系统\",\"text\":\"完成库存预热、令牌桶限流、异步下单与订单状态补偿，压测峰值 1.2 万 QPS，超卖 0 单。\"}],\"contentMd\":\"[虚构草稿正文，不在示例中展示]\"}','{\"entryIds\":[3,6,7,10],\"entries\":[{\"entryId\":3,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路开发，负责订单状态机与幂等改造，重复下单率由 0.8% 降至 0.1%。\",\"entryType\":\"internship\"},{\"entryId\":7,\"title\":\"高并发秒杀系统\",\"text\":\"完成库存预热、令牌桶限流、异步下单与订单状态补偿，压测峰值 1.2 万 QPS，超卖 0 单。\",\"entryType\":\"project\"},{\"entryId\":6,\"title\":\"分布式任务调度系统\",\"text\":\"实现 Netty RPC 通信与 ZooKeeper 选主和任务分片，单集群 200 个执行器，调度延迟 P99 小于 200ms。\",\"entryType\":\"project\"},{\"entryId\":10,\"title\":\"MySQL\",\"text\":\"熟悉索引优化、事务隔离级别、explain 执行计划分析，使用年限 2 年。\",\"entryType\":\"skill\"}],\"jdText\":\"字节跳动 后端开发工程师\",\"jobTargetId\":2,\"focus\":\"comprehensive\"}','2026-11-08',0,'settled',0,0,'2026-11-08 20:38:12','2026-11-08 20:38:13','2026-11-08 20:39:02','2026-11-08 20:43:12'),(3,3,'diagnose',NULL,'SUCCESS',100,NULL,1,NULL,'{\"resumeId\":3,\"jd\":\"腾讯科技 Java 后端开发\",\"deliveryId\":1}','2026-11-12',0,'settled',0,1,'2026-11-12 09:43:40','2026-11-12 09:43:41','2026-11-12 09:44:12','2026-11-12 09:48:40'),(4,2,'diagnose',NULL,'SUCCESS',100,NULL,2,NULL,'{\"resumeId\":1,\"jd\":\"字节跳动 后端开发工程师\",\"deliveryId\":2}','2026-11-09',0,'settled',0,1,'2026-11-09 21:02:01','2026-11-09 21:02:02','2026-11-09 21:02:35','2026-11-09 21:07:01'),(5,2,'interview_gen',NULL,'SUCCESS',100,NULL,1,NULL,'{\"deliveryId\":3,\"questionCount\":6,\"skills\":[\"Java\",\"Spring Cloud\",\"MySQL\"],\"jdText\":\"字节跳动 后端开发工程师\"}','2026-11-11',0,'settled',0,1,'2026-11-11 21:03:40','2026-11-11 21:03:41','2026-11-11 21:03:55','2026-11-11 21:08:40'),(6,2,'resume_parse',1,'FAIL',0,'文档解析超时（超过 5 分钟），已退还配额',NULL,NULL,'{\"fileName\":\"broken-scan.pdf\",\"reason\":\"timeout\"}','2026-10-21',0,'refunded',1,1,'2026-10-21 10:12:00','2026-10-21 10:12:01','2026-10-21 10:17:02','2026-10-21 10:17:00'),(7,2,'diagnose',NULL,'SUCCESS',100,NULL,3,NULL,'{\"resumeId\":1,\"deliveryId\":2,\"jobTargetId\":2,\"jd\":\"岗位职责：负责 Java 后端服务开发与性能优化。任职要求：熟悉 Spring Boot、MySQL、Redis，具备分布式系统设计经验，理解幂等与事务。\",\"sourceSnapshot\":[{\"entryId\":2,\"order\":1,\"title\":\"华中科技大学 · 计算机科学与技术 · 本科\",\"text\":\"2019.09-2023.06 就读于华中科技大学计算机科学与技术专业，本科，GPA 3.6/4.0。\"},{\"entryId\":5,\"order\":2,\"title\":\"校园二手交易平台\",\"text\":\"担任后端负责人，使用 Spring Boot + MySQL + Redis 实现商品发布、检索与订单流程，日均订单 300+，接口平均响应 80ms。\"},{\"entryId\":3,\"order\":3,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路开发，负责订单状态机与幂等改造，将重复下单率由 0.8% 降至 0.1%。\"},{\"entryId\":9,\"order\":4,\"title\":\"Java\",\"text\":\"熟练：Spring Boot、MyBatis-Plus、JUC 并发工具，使用年限 3 年。\"}],\"usernameSnapshot\":\"demo\",\"positionSnapshot\":\"字节跳动 · 后端开发工程师\"}','2026-11-08',0,'settled',0,1,'2026-11-08 15:48:56','2026-11-08 15:48:56','2026-11-08 15:48:56','2026-11-08 15:53:56'),(20,2,'interview_gen',3,'SUCCESS',100,NULL,5,NULL,'{\"deliveryId\":3,\"jobTargetId\":3,\"company\":\"阿里巴巴\",\"position\":\"Java 研发工程师\",\"jd\":\"岗位职责：1. 负责电商中台服务的研发与维护；2. 参与核心接口性能优化，保障大促稳定性；3. 参与技术方案评审与代码评审。任职要求：1. Java 基础扎实，熟悉集合与并发编程；2. 熟悉 Spring Cloud 微服务体系；3. 熟悉 MySQL 分库分表与索引优化；4. 有大促保障经验者优先。\",\"focus\":\"comprehensive\",\"abilityCount\":11}','2026-11-08',0,'settled',0,0,'2026-11-08 16:35:44','2026-11-08 16:35:44','2026-11-08 16:35:44','2026-11-08 16:40:44'),(21,2,'resume_generate',NULL,'SUCCESS',100,NULL,NULL,'{\"draftTaskId\":21,\"items\":[{\"entryId\":2,\"order\":1,\"title\":\"华中科技大学 · 计算机科学与技术 · 本科\",\"text\":\"school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\"},{\"entryId\":3,\"order\":2,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\"},{\"entryId\":5,\"order\":3,\"title\":\"校园二手交易平台\",\"text\":\"设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\"},{\"entryId\":9,\"order\":4,\"title\":\"Java\",\"text\":\"level：熟练；years：3\"},{\"entryId\":10,\"order\":5,\"title\":\"MySQL\",\"text\":\"level：熟悉；years：2\"},{\"entryId\":11,\"order\":6,\"title\":\"软件设计师（中级）\",\"text\":\"level：国家级中级；date：2022.05\"}],\"contentMd\":\"# 演示用户\\n\\n## 华中科技大学 · 计算机科学与技术 · 本科\\n- school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\\n\\n## 字节跳动 · 后端开发实习生\\n- 参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\\n\\n## 校园二手交易平台\\n- 设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\\n\\n## Java\\n- level：熟练；years：3\\n\\n## MySQL\\n- level：熟悉；years：2\\n\\n## 软件设计师（中级）\\n- level：国家级中级；date：2022.05\\n\\n\"}','{\"entryIds\":[3,2,5,9,10,11],\"entries\":[{\"entryId\":3,\"entryType\":\"internship\",\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\"},{\"entryId\":2,\"entryType\":\"education\",\"title\":\"华中科技大学 · 计算机科学与技术 · 本科\",\"text\":\"school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\"},{\"entryId\":5,\"entryType\":\"project\",\"title\":\"校园二手交易平台\",\"text\":\"设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\"},{\"entryId\":9,\"entryType\":\"skill\",\"title\":\"Java\",\"text\":\"level：熟练；years：3\"},{\"entryId\":10,\"entryType\":\"skill\",\"title\":\"MySQL\",\"text\":\"level：熟悉；years：2\"},{\"entryId\":11,\"entryType\":\"certificate\",\"title\":\"软件设计师（中级）\",\"text\":\"level：国家级中级；date：2022.05\"}],\"nickname\":\"演示用户\",\"targetPosition\":\"\",\"jdText\":\"\",\"jobTargetId\":null}','2026-11-08',0,'settled',0,0,'2026-11-08 16:39:44','2026-11-08 16:39:44','2026-11-08 16:39:44','2026-11-08 16:44:44'),(22,2,'diagnose',NULL,'SUCCESS',100,NULL,7,NULL,'{\"resumeId\":19,\"deliveryId\":2,\"jobTargetId\":2,\"jd\":\"AI\\n求职助手\\nCareer Copilot\\n求职工作台\\n首\\n工作台\\n能\\n个人能力库\\n历\\n简历工作台\\n诊\\nAI 简历诊断\\n投\\n投递看板\\n面\\n模拟面试\\n我\\n个人中心\\n今日 AI 配额\\n47 / 50\\n退出登录\\nAI 求职助手\\n/\\nAI 简历诊断\\n11月8日周日\\n演\\n演示用户\\n求职者\\nAI 简历诊断\\n对照目标 JD，从技能、项目、教育和表达四个维度找出最值得改的地方。\\n\\n每次诊断消耗 1 次 AI 配额\\n01\\n选择要诊断的简历\\n提交时会冻结当前版本内容\\n\\n02\\n关联投递（可选）\\n从投递发起会自动带出岗位上下文\\n\\n03\\n粘贴目标 JD\\n建议保留职责与任职要求，50~8000 字\\n\\n把目标岗位的完整岗位描述粘贴到这里...\\n\\n0 / 8000\\n0 字\\n诊断历史\\n报告正文保留 180 天\\n\\n\\n74\\n后端开发工程师\\n2026-11-09 21:02:35 · 降级结果\\n查看报告 →\\n\\n75\\n字节跳动 · 后端开发工程师\\n2026-11-08 15:48:56 · 成功\\n查看报告 →\\n诊断报告 · 2026-11-09 21:02:35\\n后端开发工程师\\n报告 ID #2 · 耗时 44 秒 · 5310 tokens\\n\\n74\\n/ 100\\n技能匹配\\n80\\n权重 35%\\n项目经历\\n76\\n权重 30%\\n教育背景\\n70\\n权重 20%\\n表达质量\\n61\\n权重 15%\\n逐条改写建议\\n采纳会记录在报告中，保存版本时可作为调整依据。\\n\\n已采纳 0 / 2\\n经历 #5\\n\\n未采纳\\n已采纳\\n原表达\\n设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\\n\\n建议改写\\n主导校园二手交易平台商品与订单域设计，以 Redis 热点缓存 + 分布式锁支撑日均 300 单、5000 用户。\\n\\n问题\\n成果数字与职责混在一起，缺少结果前置。\\n建议\\n把结果前置到条目首句，技术方案用括号补充。\\n经历 #3\\n\\n未采纳\\n已采纳\\n原表达\\n参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\\n\\n建议改写\\n负责电商交易订单模块的状态机改造与幂等设计，重复下单率由 0.8% 降至 0.1%。\\n\\n问题\\n缺少量化结果。\\n建议\\n补充重复下单率下降幅度。\\n已跳过条目\\n#99 · entry_id_not_found\\n请先采纳至少一条改写建议\",\"sourceSnapshot\":[{\"entryId\":2,\"order\":1,\"title\":\"华中科技大学 · 计算机科学与技术 · 本科\",\"text\":\"school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\"},{\"entryId\":3,\"order\":2,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\"},{\"entryId\":5,\"order\":3,\"title\":\"校园二手交易平台\",\"text\":\"设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\"},{\"entryId\":9,\"order\":4,\"title\":\"Java\",\"text\":\"level：熟练；years：3\"},{\"entryId\":10,\"order\":5,\"title\":\"MySQL\",\"text\":\"level：熟悉；years：2\"},{\"entryId\":11,\"order\":6,\"title\":\"软件设计师（中级）\",\"text\":\"level：国家级中级；date：2022.05\"}],\"usernameSnapshot\":\"demo\",\"positionSnapshot\":\"字节跳动 · 后端开发工程师\"}','2026-11-08',0,'settled',0,0,'2026-11-08 16:40:29','2026-11-08 16:40:29','2026-11-08 16:40:29','2026-11-08 16:45:29');
/*!40000 ALTER TABLE `ai_task` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `delivery_record`
--

DROP TABLE IF EXISTS `delivery_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `delivery_record` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '投递记录主键',
  `user_id` bigint(20) NOT NULL COMMENT '归属用户 ID（逻辑外键 → user.id）',
  `job_target_id` bigint(20) NOT NULL COMMENT '关联岗位目标 ID（逻辑外键 → job_target.id）；公司/岗位/JD 一律回读该表，本表不冗余',
  `status` varchar(20) NOT NULL DEFAULT 'pending' COMMENT '当前状态：pending/applied/exam/interview/offer/rejected（六值；offer、rejected 为终态）',
  `delivery_date` date NOT NULL COMMENT '投递日期（默认当天；用户可填未来计划日期；不参与待办窗口计算）',
  `exam_time` datetime DEFAULT NULL COMMENT '笔试时间（待办：24 小时内区间）',
  `interview_time` datetime DEFAULT NULL COMMENT '面试时间（待办：24 小时内区间）',
  `deadline` date DEFAULT NULL COMMENT '投递截止日期（待办：72 小时内区间；用户确认后的最终值）',
  `skill_req` varchar(500) DEFAULT NULL COMMENT '技能要求（用户在表单确认/修改后的最终值，与 job_target.skills 不同步）',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注（≤500 字）',
  `status_history` json DEFAULT NULL COMMENT '状态变更历史 JSON：[{from,to,changedAt}]；与状态更新同事务追加，不建第 12 张表',
  `deleted` tinyint(1) NOT NULL DEFAULT '0' COMMENT '逻辑删除：0=正常，1=已删除（界面不提供恢复入口）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_delivery_record_user_status` (`user_id`,`status`),
  KEY `idx_delivery_record_user_exam` (`user_id`,`exam_time`),
  KEY `idx_delivery_record_user_interview` (`user_id`,`interview_time`),
  KEY `idx_delivery_record_user_deadline` (`user_id`,`deadline`)
) ENGINE=InnoDB AUTO_INCREMENT=13 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='投递记录表（业务域，M4 唯一写入）：看板六列、待办提醒、状态迁移审计';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `delivery_record`
--

LOCK TABLES `delivery_record` WRITE;
/*!40000 ALTER TABLE `delivery_record` DISABLE KEYS */;
INSERT INTO `delivery_record` VALUES (1,3,1,'interview','2026-11-05','2026-11-12 14:00:00','2026-11-08 02:24:28','2026-12-15','Java,Spring Boot,MySQL,Redis','一面已过，二面准备中','[{\"to\": \"applied\", \"from\": \"pending\", \"changedAt\": \"2026-11-05 10:12:03\"}, {\"to\": \"exam\", \"from\": \"applied\", \"changedAt\": \"2026-11-09 09:30:41\"}, {\"to\": \"interview\", \"from\": \"exam\", \"changedAt\": \"2026-11-12 18:02:17\"}]',0,'2026-11-05 10:12:03','2026-11-12 18:02:17'),(2,2,2,'rejected','2026-11-08',NULL,NULL,'2026-11-30','Go,Java,MySQL,Redis,Kafka','内推码已用，等笔试通知','[{\"to\": \"applied\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 21:04:52\"}, {\"to\": \"exam\", \"from\": \"applied\", \"changedAt\": \"2026-11-08 16:39:07\"}, {\"to\": \"rejected\", \"from\": \"exam\", \"changedAt\": \"2026-11-08 16:39:12\"}]',0,'2026-11-08 21:04:52','2026-11-08 16:39:13'),(3,2,3,'exam','2026-11-10','2026-11-08 17:24:28',NULL,'2026-12-20','Java,Spring Cloud,MySQL,分库分表','笔试链接已收到','[{\"to\": \"applied\", \"from\": \"pending\", \"changedAt\": \"2026-11-10 09:15:20\"}, {\"to\": \"exam\", \"from\": \"applied\", \"changedAt\": \"2026-11-11 20:33:08\"}]',0,'2026-11-10 09:15:20','2026-11-11 20:33:08'),(4,4,4,'offer','2026-11-08','2026-11-08 18:22:21','2026-11-09 18:22:21','2026-11-10','Java、Spring Boot、MySQL','联调投递记录（编辑）','[{\"to\": \"pending\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:22:21\"}, {\"to\": \"applied\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:22:21\"}, {\"to\": \"exam\", \"from\": \"applied\", \"changedAt\": \"2026-11-08 16:22:21\"}, {\"to\": \"interview\", \"from\": \"exam\", \"changedAt\": \"2026-11-08 16:22:21\"}, {\"to\": \"exam\", \"from\": \"interview\", \"changedAt\": \"2026-11-08 16:22:21\"}, {\"to\": \"interview\", \"from\": \"exam\", \"changedAt\": \"2026-11-08 16:22:21\"}, {\"to\": \"offer\", \"from\": \"interview\", \"changedAt\": \"2026-11-08 16:22:21\"}]',1,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(5,4,5,'applied','2026-11-08','2026-11-08 18:22:21','2026-11-09 18:22:21','2026-11-10','Java、Spring Boot、MySQL','联调面试投递','[{\"to\": \"applied\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:22:21\"}]',1,'2026-11-08 16:22:22','2026-11-08 16:22:22'),(6,4,6,'pending','2026-11-08','2026-11-08 18:22:21','2026-11-09 18:22:21','2026-11-10','Java、Spring Boot、MySQL','删除幂等测试','[{\"to\": \"pending\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:22:21\"}]',1,'2026-11-08 16:22:22','2026-11-08 16:22:21'),(7,5,7,'offer','2026-11-08','2026-11-08 18:28:12','2026-11-09 18:28:12','2026-11-10','Java、Spring Boot、MySQL','联调投递记录（编辑）','[{\"to\": \"pending\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:28:12\"}, {\"to\": \"applied\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:28:12\"}, {\"to\": \"exam\", \"from\": \"applied\", \"changedAt\": \"2026-11-08 16:28:12\"}, {\"to\": \"interview\", \"from\": \"exam\", \"changedAt\": \"2026-11-08 16:28:12\"}, {\"to\": \"exam\", \"from\": \"interview\", \"changedAt\": \"2026-11-08 16:28:12\"}, {\"to\": \"interview\", \"from\": \"exam\", \"changedAt\": \"2026-11-08 16:28:12\"}, {\"to\": \"offer\", \"from\": \"interview\", \"changedAt\": \"2026-11-08 16:28:12\"}]',1,'2026-11-08 16:28:13','2026-11-08 16:28:13'),(8,5,8,'applied','2026-11-08','2026-11-08 18:28:12','2026-11-09 18:28:12','2026-11-10','Java、Spring Boot、MySQL','联调面试投递','[{\"to\": \"applied\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:28:12\"}]',1,'2026-11-08 16:28:13','2026-11-08 16:28:13'),(9,5,9,'pending','2026-11-08','2026-11-08 18:28:12','2026-11-09 18:28:12','2026-11-10','Java、Spring Boot、MySQL','删除幂等测试','[{\"to\": \"pending\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:28:12\"}]',1,'2026-11-08 16:28:13','2026-11-08 16:28:12'),(10,6,10,'offer','2026-11-08','2026-11-08 18:30:12','2026-11-09 18:30:12','2026-11-10','Java、Spring Boot、MySQL','联调投递记录（编辑）','[{\"to\": \"pending\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:30:12\"}, {\"to\": \"applied\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:30:12\"}, {\"to\": \"exam\", \"from\": \"applied\", \"changedAt\": \"2026-11-08 16:30:12\"}, {\"to\": \"interview\", \"from\": \"exam\", \"changedAt\": \"2026-11-08 16:30:12\"}, {\"to\": \"exam\", \"from\": \"interview\", \"changedAt\": \"2026-11-08 16:30:12\"}, {\"to\": \"interview\", \"from\": \"exam\", \"changedAt\": \"2026-11-08 16:30:12\"}, {\"to\": \"offer\", \"from\": \"interview\", \"changedAt\": \"2026-11-08 16:30:12\"}]',1,'2026-11-08 16:30:13','2026-11-08 16:30:13'),(11,6,11,'applied','2026-11-08','2026-11-08 18:30:12','2026-11-09 18:30:12','2026-11-10','Java、Spring Boot、MySQL','联调面试投递','[{\"to\": \"applied\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:30:12\"}]',1,'2026-11-08 16:30:13','2026-11-08 16:30:13'),(12,6,12,'pending','2026-11-08','2026-11-08 18:30:12','2026-11-09 18:30:12','2026-11-10','Java、Spring Boot、MySQL','删除幂等测试','[{\"to\": \"pending\", \"from\": \"pending\", \"changedAt\": \"2026-11-08 16:30:12\"}]',1,'2026-11-08 16:30:13','2026-11-08 16:30:12');
/*!40000 ALTER TABLE `delivery_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `job_target`
--

DROP TABLE IF EXISTS `job_target`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `job_target` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '岗位目标主键',
  `user_id` bigint(20) NOT NULL COMMENT '归属用户 ID（逻辑外键 → user.id）',
  `company` varchar(100) NOT NULL COMMENT '公司名称（≤100 字；写入前 trim）',
  `position` varchar(100) NOT NULL COMMENT '岗位名称（≤100 字；写入前 trim）',
  `jd_raw` mediumtext COMMENT 'JD 原文（≤8000 字；AI 解析前的原始快照）',
  `skills` varchar(500) DEFAULT NULL COMMENT 'AI 解析出的技能要求（原始值，不与 delivery_record.skill_req 同步）',
  `highlights` text COMMENT 'AI 解析出的要点摘要 JSON（数组）',
  `deadline` date DEFAULT NULL COMMENT 'AI 解析出的截止日期（原始值，仅溯源；待办/展示一律以 delivery_record.deadline 为准）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间（JD 变更时更新）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_job_target_user_company_position` (`user_id`,`company`,`position`)
) ENGINE=InnoDB AUTO_INCREMENT=13 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='岗位目标表（事实域，M4 唯一写入）：同一"用户+公司+岗位"只保留一份 JD，被投递/诊断/面试三方复用';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `job_target`
--

LOCK TABLES `job_target` WRITE;
/*!40000 ALTER TABLE `job_target` DISABLE KEYS */;
INSERT INTO `job_target` VALUES (1,3,'腾讯科技','Java 后端开发','岗位职责：1. 负责游戏运营后台服务端的设计与开发；2. 参与活动配置、数据导出、对账等核心模块；3. 参与服务性能优化与稳定性建设。任职要求：1. 熟悉 Java 基础与 JVM 内存模型；2. 熟悉 Spring Boot、MyBatis 等主流框架；3. 熟悉 MySQL 索引与事务，了解 Redis 缓存设计；4. 有高并发或大数据量处理经验者优先。','Java,Spring Boot,MyBatis,MySQL,Redis,JVM','[\"要求 JVM 内存模型\",\"要求 MySQL 索引与事务\",\"偏好高并发经验\"]','2026-12-15','2026-10-15 10:00:00','2026-10-15 10:00:00'),(2,2,'字节跳动','后端开发工程师','岗位职责：1. 负责电商交易链路服务端研发；2. 负责订单、履约等核心域的系统设计与稳定性保障；3. 参与服务治理与容量规划。任职要求：1. 熟练掌握 Go 或 Java 至少一门语言；2. 熟悉 MySQL、Redis、Kafka 等中间件；3. 具备分布式系统设计能力，理解幂等、最终一致性；4. 有大型交易系统经验者优先。','Go,Java,MySQL,Redis,Kafka,分布式系统,幂等','[\"强调幂等与最终一致性\",\"要求 Kafka 使用经验\",\"交易链路经验优先\"]','2026-11-30','2026-10-28 09:20:00','2026-10-28 09:20:00'),(3,2,'阿里巴巴','Java 研发工程师','岗位职责：1. 负责电商中台服务的研发与维护；2. 参与核心接口性能优化，保障大促稳定性；3. 参与技术方案评审与代码评审。任职要求：1. Java 基础扎实，熟悉集合与并发编程；2. 熟悉 Spring Cloud 微服务体系；3. 熟悉 MySQL 分库分表与索引优化；4. 有大促保障经验者优先。','Java,Spring Cloud,MySQL,分库分表,JUC','[\"要求并发编程能力\",\"要求分库分表经验\",\"大促保障经验优先\"]','2026-12-20','2026-11-01 15:40:00','2026-11-01 15:40:00'),(4,4,'贵州星河科技有限公司','Java 后端开发工程师','岗位：Java 后端开发工程师\n公司：贵州星河科技有限公司\n岗位职责：负责招聘业务后端服务、简历诊断和异步任务平台建设。\n任职要求：熟悉 Java、Spring Boot、MySQL、Redis、Docker，具备高并发系统设计经验。\n工作地点：贵阳。','Java,Spring Boot,MySQL,Redis,Docker','[\"岗位：Java 后端开发工程师\",\"公司：贵州星河科技有限公司\",\"工作地点：贵阳。\"]',NULL,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(5,4,'贵州星河科技有限公司','Java 后端开发工程师（面试）','岗位：Java 后端开发工程师\n公司：贵州星河科技有限公司\n岗位职责：负责招聘业务后端服务、简历诊断和异步任务平台建设。\n任职要求：熟悉 Java、Spring Boot、MySQL、Redis、Docker，具备高并发系统设计经验。\n工作地点：贵阳。',NULL,NULL,NULL,'2026-11-08 16:22:22','2026-11-08 16:22:22'),(6,4,'贵州星河科技有限公司','联调待删除岗位',NULL,NULL,NULL,NULL,'2026-11-08 16:22:22','2026-11-08 16:22:22'),(7,5,'贵州星河科技有限公司','Java 后端开发工程师','岗位：Java 后端开发工程师\n公司：贵州星河科技有限公司\n岗位职责：负责招聘业务后端服务、简历诊断和异步任务平台建设。\n任职要求：熟悉 Java、Spring Boot、MySQL、Redis、Docker，具备高并发系统设计经验。\n工作地点：贵阳。','Java,Spring Boot,MySQL,Redis,Docker','[\"岗位：Java 后端开发工程师\",\"公司：贵州星河科技有限公司\",\"工作地点：贵阳。\"]',NULL,'2026-11-08 16:28:13','2026-11-08 16:28:13'),(8,5,'贵州星河科技有限公司','Java 后端开发工程师（面试）','岗位：Java 后端开发工程师\n公司：贵州星河科技有限公司\n岗位职责：负责招聘业务后端服务、简历诊断和异步任务平台建设。\n任职要求：熟悉 Java、Spring Boot、MySQL、Redis、Docker，具备高并发系统设计经验。\n工作地点：贵阳。',NULL,NULL,NULL,'2026-11-08 16:28:13','2026-11-08 16:28:13'),(9,5,'贵州星河科技有限公司','联调待删除岗位',NULL,NULL,NULL,NULL,'2026-11-08 16:28:13','2026-11-08 16:28:13'),(10,6,'贵州星河科技有限公司','Java 后端开发工程师','岗位：Java 后端开发工程师\n公司：贵州星河科技有限公司\n岗位职责：负责招聘业务后端服务、简历诊断和异步任务平台建设。\n任职要求：熟悉 Java、Spring Boot、MySQL、Redis、Docker，具备高并发系统设计经验。\n工作地点：贵阳。','Java,Spring Boot,MySQL,Redis,Docker','[\"岗位：Java 后端开发工程师\",\"公司：贵州星河科技有限公司\",\"工作地点：贵阳。\"]',NULL,'2026-11-08 16:30:13','2026-11-08 16:30:13'),(11,6,'贵州星河科技有限公司','Java 后端开发工程师（面试）','岗位：Java 后端开发工程师\n公司：贵州星河科技有限公司\n岗位职责：负责招聘业务后端服务、简历诊断和异步任务平台建设。\n任职要求：熟悉 Java、Spring Boot、MySQL、Redis、Docker，具备高并发系统设计经验。\n工作地点：贵阳。',NULL,NULL,NULL,'2026-11-08 16:30:13','2026-11-08 16:30:13'),(12,6,'贵州星河科技有限公司','联调待删除岗位',NULL,NULL,NULL,NULL,'2026-11-08 16:30:13','2026-11-08 16:30:13');
/*!40000 ALTER TABLE `job_target` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `mock_interview_record`
--

DROP TABLE IF EXISTS `mock_interview_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `mock_interview_record` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '模拟面试记录主键',
  `user_id` bigint(20) NOT NULL COMMENT '归属用户 ID（逻辑外键 → user.id）',
  `delivery_id` bigint(20) NOT NULL COMMENT '来源投递记录 ID（逻辑外键 → delivery_record.id；发起面试必填，与投递同事务物理删除）',
  `job_target_id` bigint(20) NOT NULL COMMENT '岗位目标 ID（逻辑外键 → job_target.id；出题上下文来源）',
  `questions_json` text COMMENT '题单 JSON：[{no,category,question}]；category ∈ 深挖/八股/行为；有 JD 6 题、无 JD 5 题',
  `answers_json` mediumtext COMMENT '作答 JSON：[{no,answer,answeredAt}]；每题 ≤2000 字，6 题合计逼近 TEXT 64KB 上限故用 MEDIUMTEXT',
  `feedback_json` mediumtext COMMENT '三段式点评 JSON：[{no,good,bad,sample}]（优点/问题/示范答案）',
  `request_log_json` mediumtext COMMENT '同步点评幂等台账：requestId、载荷摘要、不可变 resultRef 原响应快照、quotaOperationId 和起止时间；同请求回放原结果',
  `progress_index` int(11) NOT NULL DEFAULT '0' COMMENT '已完成题数（断点续答据此定位下一题）',
  `review_text` text COMMENT '复盘文本（服务端模板拼装，不调用 AI、不消耗配额）',
  `archived` tinyint(1) NOT NULL DEFAULT '0' COMMENT '归档标记：1=已归档到投递记录（一场面试只能归档一次，归档后只读）',
  `archive_time` datetime DEFAULT NULL COMMENT '归档时间（archived=1 时必填）',
  `status` varchar(20) NOT NULL DEFAULT 'created' COMMENT '状态：created=已创建，answering=作答中，reviewed=已复盘，archived=已归档',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_mock_interview_record_user_created` (`user_id`,`created_at`),
  KEY `idx_mock_interview_record_delivery` (`delivery_id`),
  KEY `idx_mock_interview_record_created` (`created_at`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='模拟面试记录表（业务域，M5 唯一写入）：题单、作答、点评、复盘、归档与断点续答';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `mock_interview_record`
--

LOCK TABLES `mock_interview_record` WRITE;
/*!40000 ALTER TABLE `mock_interview_record` DISABLE KEYS */;
INSERT INTO `mock_interview_record` VALUES (1,2,3,3,'[{\"no\":1,\"category\":\"深挖\",\"question\":\"你的秒杀系统是如何防止超卖的？请说明具体机制。\"},{\"no\":2,\"category\":\"八股\",\"question\":\"请解释 MySQL 索引失效的常见场景。\"},{\"no\":3,\"category\":\"行为\",\"question\":\"讲一次你和同事在技术方案上产生分歧的经历。\"},{\"no\":4,\"category\":\"深挖\",\"question\":\"分布式锁在 Redis 主从切换时可能失效，你如何应对？\"},{\"no\":5,\"category\":\"八股\",\"question\":\"JVM 内存模型中，对象在什么情况下会晋升到老年代？\"},{\"no\":6,\"category\":\"行为\",\"question\":\"如果给你两周时间优化一个慢查询接口，你会怎么做？\"}]','[{\"no\":1,\"answer\":\"先用 Redis 预扣库存，Lua 脚本保证原子性，下单成功后再异步落库扣减，最后用消息补偿对齐。\",\"answeredAt\":\"2026-11-11 21:05:12\"},{\"no\":2,\"answer\":\"对索引列做函数运算、隐式类型转换、前导模糊匹配、or 条件部分无索引都会失效。\",\"answeredAt\":\"2026-11-11 21:08:40\"}]','[{\"no\":1,\"good\":\"提到了 Lua 保证原子性，思路正确。\",\"bad\":\"没有说明预扣库存与落库失败时的补偿细节。\",\"sample\":\"典型回答：Redis 预扣 + Lua 原子扣减 + 异步落库 + 定时对账补偿，三者缺一不可。\"},{\"no\":2,\"good\":\"四类场景基本覆盖。\",\"bad\":\"没有提到联合索引的最左前缀原则导致的部分失效。\",\"sample\":\"典型回答：函数运算、隐式转换、前导模糊、or 条件、最左前缀不匹配都会失效。\"}]','[{\"requestId\":\"123e4567-e89b-42d3-a456-426614174000\",\"payloadDigest\":\"1a18c854e335507db3e15a962689857e3a0395af56fbcf316536fe99b9226ad1\",\"resultIndex\":0,\"resultRef\":{\"index\":0,\"answer\":\"先用 Redis 预扣库存，Lua 脚本保证原子性，下单成功后再异步落库扣减，最后用消息补偿对齐。\",\"feedback\":{\"good\":\"提到了 Lua 保证原子性，思路正确。\",\"bad\":\"没有说明预扣库存与落库失败时的补偿细节。\",\"sample\":\"典型回答：Redis 预扣 + Lua 原子扣减 + 异步落库 + 定时对账补偿，三者缺一不可。\"},\"progressIndex\":1},\"quotaOperationId\":\"interview:1:123e4567-e89b-42d3-a456-426614174000\",\"startedAt\":\"2026-11-11 21:05:00\",\"completedAt\":\"2026-11-11 21:05:12\"},{\"requestId\":\"123e4567-e89b-42d3-a456-426614174001\",\"payloadDigest\":\"bd73034e376df9304f4879896ad141849d01f0e79c65dfc288f578b2e015fda0\",\"resultIndex\":1,\"resultRef\":{\"index\":1,\"answer\":\"对索引列做函数运算、隐式类型转换、前导模糊匹配、or 条件部分无索引都会失效。\",\"feedback\":{\"good\":\"四类场景基本覆盖。\",\"bad\":\"没有提到联合索引的最左前缀原则导致的部分失效。\",\"sample\":\"典型回答：函数运算、隐式转换、前导模糊、or 条件、最左前缀不匹配都会失效。\"},\"progressIndex\":2},\"quotaOperationId\":\"interview:1:123e4567-e89b-42d3-a456-426614174001\",\"startedAt\":\"2026-11-11 21:08:25\",\"completedAt\":\"2026-11-11 21:08:40\"}]',2,NULL,0,NULL,'answering','2026-11-11 21:03:55','2026-11-11 21:08:40'),(5,2,3,3,'[{\"category\":\"深挖\",\"no\":1,\"question\":\"请结合项目说明你在 Java 方面做过的最有挑战的一次优化。\"},{\"category\":\"八股\",\"no\":2,\"question\":\"请解释 Spring Cloud 的核心原理，以及在生产环境中常见的坑。\"},{\"category\":\"行为\",\"no\":3,\"question\":\"讲一次你在团队协作中推动技术方案落地的经历，你承担了什么角色？\"},{\"category\":\"深挖\",\"no\":4,\"question\":\"请结合项目说明你在 微服务 方面做过的最有挑战的一次优化。\"},{\"category\":\"八股\",\"no\":5,\"question\":\"请解释 索引 的核心原理，以及在生产环境中常见的坑。\"},{\"category\":\"行为\",\"no\":6,\"question\":\"讲一次你在团队协作中推动技术方案落地的经历，你承担了什么角色？\"}]','[{\"index\":0,\"answer\":\"\",\"answeredAt\":\"2026-11-08 16:35:49\"},{\"index\":1,\"answer\":\"赛道A迪斯尼次奥i飞鸟说你是从\",\"answeredAt\":\"2026-11-08 16:37:00\"}]','[{\"index\":0,\"good\":\"回答方向正确，能够直接回应问题。\",\"bad\":\"答案为空，无法判断你的真实思路。\",\"sample\":\"已启用本地演示逐题点评。\"},{\"index\":1,\"good\":\"回答方向正确，能够直接回应问题。\",\"bad\":\"细节不足，建议补充场景、方案选择与最终结果。\",\"sample\":\"已启用本地演示逐题点评。\"}]','[{\"requestId\":\"cc1a6c6a-5cf6-40e2-b7a8-5b34d0e93af5\",\"payloadDigest\":\"9a271f2a916b0b6ee6cecb2426f0b3206ef074578be55d9bc94f6f3fe3ab86aa\",\"resultIndex\":0,\"quotaOperationId\":\"interview:5:cc1a6c6a-5cf6-40e2-b7a8-5b34d0e93af5\",\"startedAt\":\"2026-11-08 16:35:49\",\"resultRef\":{\"index\":0,\"answer\":\"\",\"feedback\":{\"good\":\"回答方向正确，能够直接回应问题。\",\"bad\":\"答案为空，无法判断你的真实思路。\",\"sample\":\"已启用本地演示逐题点评。\"},\"progressIndex\":1},\"completedAt\":\"2026-11-08 16:35:49\"},{\"requestId\":\"5d29915b-7eeb-4e13-ad7c-cc6cab101a54\",\"payloadDigest\":\"6c27bd2a7fd6cd3d28523dda4c5391697f97bd3873c9e9e611cd6e4c9a31a804\",\"resultIndex\":1,\"quotaOperationId\":\"interview:5:5d29915b-7eeb-4e13-ad7c-cc6cab101a54\",\"startedAt\":\"2026-11-08 16:37:00\",\"resultRef\":{\"index\":1,\"answer\":\"赛道A迪斯尼次奥i飞鸟说你是从\",\"feedback\":{\"good\":\"回答方向正确，能够直接回应问题。\",\"bad\":\"细节不足，建议补充场景、方案选择与最终结果。\",\"sample\":\"已启用本地演示逐题点评。\"},\"progressIndex\":2},\"completedAt\":\"2026-11-08 16:37:00\"}]',2,NULL,0,NULL,'answering','2026-11-08 16:35:44','2026-11-08 16:37:01');
/*!40000 ALTER TABLE `mock_interview_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `resume_diagnose_record`
--

DROP TABLE IF EXISTS `resume_diagnose_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `resume_diagnose_record` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '诊断记录主键',
  `user_id` bigint(20) DEFAULT NULL COMMENT '归属用户 ID（逻辑外键 → user.id）；注销时置 NULL（脱敏保留元数据）',
  `username_snapshot` varchar(50) DEFAULT NULL COMMENT '用户名快照；注销时改写为"已注销"',
  `position_snapshot` varchar(100) DEFAULT NULL COMMENT '目标岗位名称快照（注销后仍保留，是唯一可展示的岗位信息）',
  `resume_id` bigint(20) DEFAULT NULL COMMENT '被诊断简历版本 ID（逻辑外键 → user_resume.id）；注销/版本物理删除时置 NULL',
  `job_target_id` bigint(20) DEFAULT NULL COMMENT '岗位目标 ID（逻辑外键 → job_target.id）；注销/物理删除时置 NULL',
  `delivery_id` bigint(20) DEFAULT NULL COMMENT '来源投递记录 ID（可选；从投递详情发起诊断时写入）；注销/物理删除时置 NULL',
  `task_id` bigint(20) DEFAULT NULL COMMENT '产出本报告的异步任务 ID（逻辑外键 → ai_task.id）；注销时置 NULL',
  `score` int(11) DEFAULT NULL COMMENT '四维加权总分 0~100（后端按固定权重计算，不接受模型总分）；失败记录为 NULL',
  `report_json` mediumtext COMMENT '四维报告 JSON：{score,dims[4],items[{...,adopted}],skipped[{entryId,reason}],sourceSnapshot}；过期或注销时置 NULL',
  `status` varchar(20) NOT NULL COMMENT '容错状态：success=成功，degraded=降级（部分建议被剔除），failed=失败（无默认值，由应用显式写入）',
  `fail_reason` varchar(500) DEFAULT NULL COMMENT '失败原因（≤500 字，仅元数据，不含正文）',
  `cost_seconds` int(11) DEFAULT NULL COMMENT 'AI 调用总耗时（秒）',
  `tokens` int(11) DEFAULT NULL COMMENT '本次诊断 token 消耗合计（输入+输出）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '诊断时间（精确到秒）',
  PRIMARY KEY (`id`),
  KEY `idx_resume_diagnose_record_user_created` (`user_id`,`created_at`),
  KEY `idx_resume_diagnose_record_created` (`created_at`),
  KEY `idx_resume_diagnose_record_resume` (`resume_id`)
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='简历诊断记录表（业务域，M3 唯一写入）：四维报告、降级标记、注销后脱敏保留';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `resume_diagnose_record`
--

LOCK TABLES `resume_diagnose_record` WRITE;
/*!40000 ALTER TABLE `resume_diagnose_record` DISABLE KEYS */;
INSERT INTO `resume_diagnose_record` VALUES (1,3,'chenwei','Java 后端开发',3,1,1,3,68,'{\"score\":68,\"dims\":[{\"key\":\"skill\",\"name\":\"技能匹配\",\"weight\":0.35,\"score\":72},{\"key\":\"project\",\"name\":\"项目经历\",\"weight\":0.30,\"score\":70},{\"key\":\"education\",\"name\":\"教育背景\",\"weight\":0.20,\"score\":66},{\"key\":\"expression\",\"name\":\"表达质量\",\"weight\":0.15,\"score\":57}],\"items\":[{\"entryId\":1,\"original\":\"参与游戏运营后台的接口开发，负责活动配置与数据导出模块。\",\"rewrite\":\"主导游戏运营后台活动配置与数据导出模块的接口设计与开发，覆盖日均 200 万次调用。\",\"problem\":\"职责动词偏弱，缺少规模数据支撑。\",\"suggestion\":\"把参与改为主导或负责，并补充调用量、模块数量等可验证指标。\",\"verdict\":\"rewritten\",\"adopted\":false}],\"skipped\":[],\"sourceSnapshot\":[{\"entryId\":1,\"order\":1,\"title\":\"腾讯科技 · 后端开发实习生\",\"text\":\"参与游戏运营后台接口开发，负责活动配置与数据导出模块，日均调用量 200 万，导出耗时由 42s 优化至 6s。\"}]}','success',NULL,38,4820,'2026-11-12 09:44:12'),(2,2,'demo','后端开发工程师',1,2,2,4,74,'{\"score\":74,\"dims\":[{\"key\":\"skill\",\"name\":\"技能匹配\",\"weight\":0.35,\"score\":80},{\"key\":\"project\",\"name\":\"项目经历\",\"weight\":0.30,\"score\":76},{\"key\":\"education\",\"name\":\"教育背景\",\"weight\":0.20,\"score\":70},{\"key\":\"expression\",\"name\":\"表达质量\",\"weight\":0.15,\"score\":61}],\"items\":[{\"entryId\":5,\"original\":\"设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\",\"rewrite\":\"主导校园二手交易平台商品与订单域设计，以 Redis 热点缓存 + 分布式锁支撑日均 300 单、5000 用户。\",\"problem\":\"成果数字与职责混在一起，缺少结果前置。\",\"suggestion\":\"把结果前置到条目首句，技术方案用括号补充。\",\"verdict\":\"rewritten\",\"adopted\":false},{\"entryId\":3,\"original\":\"参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\",\"rewrite\":\"负责电商交易订单模块的状态机改造与幂等设计，重复下单率由 0.8% 降至 0.1%。\",\"problem\":\"缺少量化结果。\",\"suggestion\":\"补充重复下单率下降幅度。\",\"verdict\":\"rewritten\",\"adopted\":false}],\"skipped\":[{\"entryId\":99,\"reason\":\"entry_id_not_found\"}],\"sourceSnapshot\":[{\"entryId\":2,\"order\":1,\"title\":\"华中科技大学 · 计算机科学与技术 · 本科\",\"text\":\"2019.09-2023.06 就读于华中科技大学计算机科学与技术专业，本科，GPA 3.6/4.0。\"},{\"entryId\":5,\"order\":2,\"title\":\"校园二手交易平台\",\"text\":\"担任后端负责人，使用 Spring Boot + MySQL + Redis 实现商品发布、检索与订单流程，日均订单 300+，接口平均响应 80ms。\"},{\"entryId\":3,\"order\":3,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路开发，负责订单状态机与幂等改造，将重复下单率由 0.8% 降至 0.1%。\"}]}','degraded',NULL,44,5310,'2026-11-09 21:02:35'),(3,2,'demo','字节跳动 · 后端开发工程师',1,2,2,7,75,'{\"score\":75,\"dims\":[{\"key\":\"skill\",\"name\":\"技能匹配\",\"weight\":0.35,\"score\":83},{\"key\":\"project\",\"name\":\"项目经历\",\"weight\":0.3,\"score\":65},{\"key\":\"education\",\"name\":\"教育背景\",\"weight\":0.2,\"score\":80},{\"key\":\"expression\",\"name\":\"表达质量\",\"weight\":0.15,\"score\":71}],\"items\":[{\"entryId\":2,\"original\":\"2019.09-2023.06 就读于华中科技大学计算机科学与技术专业，本科，GPA 3.6/4.0。\",\"rewrite\":\"主导2019.09-2023.06 就读于华中科技大学计算机科学与技术专业，本科，GPA 3.6/4.0。\",\"problem\":\"职责描述较完整，但结果与职责的层次还可以更清晰。\",\"suggestion\":\"建议采用“动作 + 技术方案 + 量化结果”的句式。\",\"verdict\":\"rewritten\",\"adopted\":false},{\"entryId\":5,\"original\":\"担任后端负责人，使用 Spring Boot + MySQL + Redis 实现商品发布、检索与订单流程，日均订单 300+，接口平均响应 80ms。\",\"rewrite\":\"主导担任后端负责人，使用 Spring Boot + MySQL + Redis 实现商品发布、检索与订单流程，日均订单 300+，接口平均响应 80ms。\",\"problem\":\"职责描述较完整，但结果与职责的层次还可以更清晰。\",\"suggestion\":\"建议采用“动作 + 技术方案 + 量化结果”的句式。\",\"verdict\":\"rewritten\",\"adopted\":false},{\"entryId\":3,\"original\":\"参与电商交易链路开发，负责订单状态机与幂等改造，将重复下单率由 0.8% 降至 0.1%。\",\"rewrite\":\"主导电商交易链路开发，负责订单状态机与幂等改造，将重复下单率由 0.8% 降至 0.1%。\",\"problem\":\"职责描述较完整，但结果与职责的层次还可以更清晰。\",\"suggestion\":\"建议采用“动作 + 技术方案 + 量化结果”的句式。\",\"verdict\":\"rewritten\",\"adopted\":false},{\"entryId\":9,\"original\":\"熟练：Spring Boot、MyBatis-Plus、JUC 并发工具，使用年限 3 年。\",\"rewrite\":\"主导熟练：Spring Boot、MyBatis-Plus、JUC 并发工具，使用年限 3 年。\",\"problem\":\"职责描述较完整，但结果与职责的层次还可以更清晰。\",\"suggestion\":\"建议采用“动作 + 技术方案 + 量化结果”的句式。\",\"verdict\":\"rewritten\",\"adopted\":false}],\"skipped\":[],\"sourceSnapshot\":[{\"entryId\":2,\"order\":1,\"title\":\"华中科技大学 · 计算机科学与技术 · 本科\",\"text\":\"2019.09-2023.06 就读于华中科技大学计算机科学与技术专业，本科，GPA 3.6/4.0。\"},{\"entryId\":5,\"order\":2,\"title\":\"校园二手交易平台\",\"text\":\"担任后端负责人，使用 Spring Boot + MySQL + Redis 实现商品发布、检索与订单流程，日均订单 300+，接口平均响应 80ms。\"},{\"entryId\":3,\"order\":3,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路开发，负责订单状态机与幂等改造，将重复下单率由 0.8% 降至 0.1%。\"},{\"entryId\":9,\"order\":4,\"title\":\"Java\",\"text\":\"熟练：Spring Boot、MyBatis-Plus、JUC 并发工具，使用年限 3 年。\"}]}','success',NULL,1,505,'2026-11-08 15:48:56'),(4,NULL,'已注销','Java 后端开发工程师',NULL,NULL,NULL,NULL,56,NULL,'success',NULL,1,282,'2026-11-08 16:22:21'),(5,NULL,'已注销','Java 后端开发工程师',NULL,NULL,NULL,NULL,56,NULL,'success',NULL,1,282,'2026-11-08 16:28:13'),(6,NULL,'已注销','Java 后端开发工程师',NULL,NULL,NULL,NULL,56,NULL,'success',NULL,1,282,'2026-11-08 16:30:12'),(7,2,'demo','字节跳动 · 后端开发工程师',19,2,2,22,80,'{\"score\":80,\"dims\":[{\"key\":\"skill\",\"name\":\"技能匹配\",\"weight\":0.35,\"score\":98},{\"key\":\"project\",\"name\":\"项目经历\",\"weight\":0.3,\"score\":65},{\"key\":\"education\",\"name\":\"教育背景\",\"weight\":0.2,\"score\":80},{\"key\":\"expression\",\"name\":\"表达质量\",\"weight\":0.15,\"score\":70}],\"items\":[{\"entryId\":2,\"original\":\"school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\",\"rewrite\":\"主导school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\",\"problem\":\"职责描述较完整，但结果与职责的层次还可以更清晰。\",\"suggestion\":\"建议采用“动作 + 技术方案 + 量化结果”的句式。\",\"verdict\":\"rewritten\",\"adopted\":false},{\"entryId\":3,\"original\":\"参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\",\"rewrite\":\"负责电商交易链路的订单模块开发，承担状态机改造与幂等设计。，并补充可量化的业务结果。\",\"problem\":\"缺少可量化结果，招聘方难以判断贡献大小。\",\"suggestion\":\"建议采用“动作 + 技术方案 + 量化结果”的句式。\",\"verdict\":\"rewritten\",\"adopted\":false},{\"entryId\":5,\"original\":\"设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\",\"rewrite\":\"负责设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。，并补充可量化的业务结果。\",\"problem\":\"缺少可量化结果，招聘方难以判断贡献大小。\",\"suggestion\":\"建议采用“动作 + 技术方案 + 量化结果”的句式。\",\"verdict\":\"rewritten\",\"adopted\":false},{\"entryId\":9,\"original\":\"level：熟练；years：3\",\"rewrite\":\"主导level：熟练；years：3\",\"problem\":\"职责描述较完整，但结果与职责的层次还可以更清晰。\",\"suggestion\":\"建议采用“动作 + 技术方案 + 量化结果”的句式。\",\"verdict\":\"rewritten\",\"adopted\":false},{\"entryId\":10,\"original\":\"level：熟悉；years：2\",\"rewrite\":\"主导level：熟悉；years：2\",\"problem\":\"职责描述较完整，但结果与职责的层次还可以更清晰。\",\"suggestion\":\"建议采用“动作 + 技术方案 + 量化结果”的句式。\",\"verdict\":\"rewritten\",\"adopted\":true},{\"entryId\":11,\"original\":\"level：国家级中级；date：2022.05\",\"rewrite\":\"主导level：国家级中级；date：2022.05\",\"problem\":\"职责描述较完整，但结果与职责的层次还可以更清晰。\",\"suggestion\":\"建议采用“动作 + 技术方案 + 量化结果”的句式。\",\"verdict\":\"rewritten\",\"adopted\":true}],\"skipped\":[],\"sourceSnapshot\":[{\"entryId\":2,\"order\":1,\"title\":\"华中科技大学 · 计算机科学与技术 · 本科\",\"text\":\"school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\"},{\"entryId\":3,\"order\":2,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\"},{\"entryId\":5,\"order\":3,\"title\":\"校园二手交易平台\",\"text\":\"设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\"},{\"entryId\":9,\"order\":4,\"title\":\"Java\",\"text\":\"level：熟练；years：3\"},{\"entryId\":10,\"order\":5,\"title\":\"MySQL\",\"text\":\"level：熟悉；years：2\"},{\"entryId\":11,\"order\":6,\"title\":\"软件设计师（中级）\",\"text\":\"level：国家级中级；date：2022.05\"}]}','success',NULL,1,1041,'2026-11-08 16:40:29');
/*!40000 ALTER TABLE `resume_diagnose_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `system_config`
--

DROP TABLE IF EXISTS `system_config`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `system_config` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '配置主键',
  `config_key` varchar(100) NOT NULL COMMENT '配置键（唯一；点分命名，如 ai.model）',
  `config_value` varchar(500) DEFAULT NULL COMMENT '配置值（统一按字符串存储，由 ConfigLoader 按类型解析；值为空串视为未配置）',
  `remark` varchar(200) DEFAULT NULL COMMENT '配置说明（管理端配置页展示）',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间（配置页"更新时间"列）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_system_config_key` (`config_key`)
) ENGINE=InnoDB AUTO_INCREMENT=28 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='系统配置表（治理域，M1 唯一写入）：13 个可热更新键；优先级高于 yml';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `system_config`
--

LOCK TABLES `system_config` WRITE;
/*!40000 ALTER TABLE `system_config` DISABLE KEYS */;
INSERT INTO `system_config` VALUES (1,'quota.daily.default','30','每用户每日 AI 配额默认值','2026-11-08 16:38:32'),(2,'ai.model','deepseek-chat','AI 模型标识','2026-11-08 16:38:32'),(3,'ai.timeout-ms','60000','单次 AI 调用超时毫秒数','2026-11-08 16:38:32'),(4,'ai.max-input-tokens','6000','单次输入 token 上限','2026-11-08 16:38:32'),(5,'ai.retry.max','3','AI 调用额外重试次数','2026-11-08 16:38:32'),(6,'ai.task.timeout-min','5','异步任务超时分钟数','2026-11-08 16:38:32'),(7,'ai.circuit.fail-rate','0.5','熔断失败率阈值','2026-11-08 16:38:32'),(8,'ai.circuit.window-min','60','熔断统计窗口分钟数','2026-11-08 16:38:32'),(9,'ai.circuit.max-calls','200','单用户日 AI 调用上限','2026-11-08 16:38:32'),(10,'ai.price.input','0.000001','输入 token 单价（元）','2026-11-08 16:38:32'),(11,'ai.price.output','0.000002','输出 token 单价（元）','2026-11-08 16:38:32'),(12,'file.keep-days','90','上传文件保留天数','2026-11-08 16:38:32'),(13,'log.ai.keep-days','180','AI 调用日志保留天数','2026-11-08 16:38:32');
/*!40000 ALTER TABLE `system_config` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `system_log`
--

DROP TABLE IF EXISTS `system_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `system_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '系统日志主键',
  `user_id` bigint(20) DEFAULT NULL COMMENT '关联用户 ID；登录失败（无有效账号）与系统定时任务为 NULL；注销后保留原值便于审计',
  `username` varchar(50) DEFAULT NULL COMMENT '用户名快照（登录失败时记输入值；用户注销后仍保留）',
  `action` varchar(50) NOT NULL COMMENT '动作类型 9 值：login/login_fail/quota_adjust/delete_all/user_disable/user_enable/file_clean/log_clean/circuit_break',
  `success` tinyint(1) NOT NULL DEFAULT '1' COMMENT '结果：1=成功，0=失败',
  `ip` varchar(50) DEFAULT NULL COMMENT '来源 IP（IPv4/IPv6 字符串，直取 X-Forwarded-For 首段或 remoteAddr）',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注（清理条数/熔断原因/被操作对象 ID 等元数据；严禁写入正文或密钥）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间（保留 180 天）',
  PRIMARY KEY (`id`),
  KEY `idx_system_log_created` (`created_at`)
) ENGINE=InnoDB AUTO_INCREMENT=75 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='系统日志表（治理域，M1 唯一写入）：九类审计动作，不含任何正文';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `system_log`
--

LOCK TABLES `system_log` WRITE;
/*!40000 ALTER TABLE `system_log` DISABLE KEYS */;
INSERT INTO `system_log` VALUES (1,1,'admin','login',1,'127.0.0.1','管理员登录成功','2026-10-31 21:24:28'),(2,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-01 21:24:28'),(3,NULL,'demo','login_fail',0,'127.0.0.1','密码错误（第 1 次）','2026-11-01 21:24:28'),(4,1,'admin','quota_adjust',1,'127.0.0.1','被操作对象 ID=2，调整类型=重置当日用量，quota_generation 0→1','2026-11-02 21:24:28'),(5,1,'admin','user_disable',1,'127.0.0.1','被操作对象 ID=3，禁用原因=账号异常登录','2026-11-03 21:24:28'),(6,1,'admin','user_enable',1,'127.0.0.1','被操作对象 ID=3，恢复原因=用户申诉通过','2026-11-03 21:24:28'),(7,NULL,NULL,'file_clean',1,'127.0.0.1','清理过期上传文件 3 个，file_path 已置空','2026-11-05 21:24:28'),(8,NULL,NULL,'log_clean',1,'127.0.0.1','删除 ai_call_log 12 条、置空 report_json 1 条、删除 system_log 5 条','2026-11-06 21:24:28'),(9,NULL,NULL,'circuit_break',0,'job-ai-circuit','熔断触发：60 分钟内失败率 62%（31/50），窗口内调用 50 ≥ 20','2026-11-05 21:24:28'),(10,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 15:48:36'),(11,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 15:48:36'),(12,3,'chenwei','login',1,'127.0.0.1','用户登录成功','2026-11-08 15:48:36'),(13,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 15:48:56'),(14,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 15:49:25'),(15,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 15:49:25'),(16,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 15:59:16'),(17,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 15:59:59'),(18,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:04:09'),(19,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:04:23'),(20,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:04:34'),(21,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:04:56'),(22,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:05:09'),(23,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:05:19'),(24,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:09:00'),(25,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:09:01'),(26,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:14:24'),(27,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:14:37'),(28,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:14:47'),(29,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:17:20'),(30,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:22:20'),(31,4,'it_mw7kdp43','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:22:20'),(32,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:22:22'),(33,1,'admin','quota_adjust',1,'127.0.0.1','targetUserId=4,override=55,generation=1','2026-11-08 16:22:22'),(34,1,'admin','user_disable',1,'127.0.0.1','targetUserId=4,status=0','2026-11-08 16:22:22'),(35,4,'it_mw7kdp43','login_fail',0,'127.0.0.1','账号已禁用或注销','2026-11-08 16:22:22'),(36,1,'admin','user_enable',1,'127.0.0.1','targetUserId=4,status=1','2026-11-08 16:22:22'),(37,4,'it_mw7kdp43','login_fail',0,'127.0.0.1','密码错误','2026-11-08 16:22:22'),(38,4,'it_mw7kdp43','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:22:22'),(39,4,'it_mw7kdp43','delete_all',1,'127.0.0.1','用户主动注销并清理个人数据','2026-11-08 16:22:22'),(40,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:24:13'),(41,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:24:26'),(42,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:24:36'),(43,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:25:45'),(44,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:26:11'),(45,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:27:31'),(46,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:27:46'),(47,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:27:56'),(48,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:28:12'),(49,5,'it_mw7kl8yf','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:28:12'),(50,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:28:13'),(51,1,'admin','quota_adjust',1,'127.0.0.1','targetUserId=5,override=55,generation=1','2026-11-08 16:28:13'),(52,1,'admin','user_disable',1,'127.0.0.1','targetUserId=5,status=0','2026-11-08 16:28:13'),(53,5,'it_mw7kl8yf','login_fail',0,'127.0.0.1','账号已禁用或注销','2026-11-08 16:28:13'),(54,1,'admin','user_enable',1,'127.0.0.1','targetUserId=5,status=1','2026-11-08 16:28:13'),(55,5,'it_mw7kl8yf','login_fail',0,'127.0.0.1','密码错误','2026-11-08 16:28:14'),(56,5,'it_mw7kl8yf','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:28:14'),(57,5,'it_mw7kl8yf','delete_all',1,'127.0.0.1','用户主动注销并清理个人数据','2026-11-08 16:28:14'),(58,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:30:11'),(59,6,'it_mw7knsod','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:30:11'),(60,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:30:13'),(61,1,'admin','quota_adjust',1,'127.0.0.1','targetUserId=6,override=55,generation=1','2026-11-08 16:30:13'),(62,1,'admin','user_disable',1,'127.0.0.1','targetUserId=6,status=0','2026-11-08 16:30:13'),(63,6,'it_mw7knsod','login_fail',0,'127.0.0.1','账号已禁用或注销','2026-11-08 16:30:13'),(64,1,'admin','user_enable',1,'127.0.0.1','targetUserId=6,status=1','2026-11-08 16:30:13'),(65,6,'it_mw7knsod','login_fail',0,'127.0.0.1','密码错误','2026-11-08 16:30:13'),(66,6,'it_mw7knsod','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:30:14'),(67,6,'it_mw7knsod','delete_all',1,'127.0.0.1','用户主动注销并清理个人数据','2026-11-08 16:30:14'),(68,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:30:26'),(69,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:30:40'),(70,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:30:50'),(71,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:33:56'),(72,1,'admin','login_fail',0,'127.0.0.1','密码错误','2026-11-08 16:37:24'),(73,1,'admin','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:37:34'),(74,2,'demo','login',1,'127.0.0.1','用户登录成功','2026-11-08 16:38:41');
/*!40000 ALTER TABLE `system_log` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `user`
--

DROP TABLE IF EXISTS `user`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `user` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '用户主键',
  `username` varchar(50) NOT NULL COMMENT '登录用户名（唯一；3~50 字符）',
  `password` varchar(100) NOT NULL COMMENT '密码密文：BCrypt（60 字符，含算法标识/代价因子/盐）',
  `nickname` varchar(50) NOT NULL DEFAULT '' COMMENT '昵称（工作台欢迎语展示，不参与鉴权）',
  `email` varchar(100) DEFAULT NULL COMMENT '邮箱（个人中心只读展示；不建唯一键，本期不做邮箱登录/找回）',
  `role` varchar(20) NOT NULL DEFAULT 'user' COMMENT '角色：user=普通用户，admin=管理员',
  `status` tinyint(1) NOT NULL DEFAULT '1' COMMENT '账号状态：1=正常，0=禁用（禁用后禁止登录且已签发令牌立即失效）',
  `quota_override` int(11) DEFAULT NULL COMMENT '个人每日 AI 配额覆盖值（0~999）；NULL=取 system_config.quota.daily.default',
  `quota_generation` bigint(20) NOT NULL DEFAULT '0' COMMENT '配额重置代次（管理员重置配额时 +1，用于退款幂等判定的代次比对）',
  `ai_call_limit_override` int(11) DEFAULT NULL COMMENT '个人日 AI 调用次数上限覆盖值（仅隔离的评测账号可设）；NULL=取 system_config.ai.circuit.max-calls',
  `last_login_at` datetime DEFAULT NULL COMMENT '最近一次登录成功时间（管理端用户详情展示）',
  `deleted` tinyint(1) NOT NULL DEFAULT '0' COMMENT '注销标记：0=未注销，1=已注销（行保留，用于审计与"用户总数不变"统计口径）',
  `deleted_at` datetime DEFAULT NULL COMMENT '注销时间（deleted=1 时写入）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '注册时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_username` (`username`),
  KEY `idx_user_nickname` (`nickname`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='用户账号表（账号域，M1 唯一写入）：注册登录、状态、配额覆盖、注销标记';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `user`
--

LOCK TABLES `user` WRITE;
/*!40000 ALTER TABLE `user` DISABLE KEYS */;
INSERT INTO `user` VALUES (1,'admin','$2b$10$EkyTtP5/Au05hoZQNFtma.dA89fenAOGy8yKWFbpRnWdO.xakaq4S','系统管理员','admin@example.com','admin',1,NULL,0,NULL,'2026-11-08 16:37:34',0,NULL,'2026-10-01 10:00:00','2026-11-08 16:37:34'),(2,'demo','$2b$10$H5mXN4rDSkUBdxQZejoF8uABP1T3uBdKunVPEi3u5f8id6jS0iGMa','演示用户','demo@example.com','user',1,50,0,NULL,'2026-11-08 16:38:41',0,NULL,'2026-10-05 14:30:00','2026-11-08 16:38:41'),(3,'chenwei','$2b$10$1WrmwIomYOD2tqsGppxcHOzPBiLD4MlbGo3lgLoVdHUnE9sVmeEji','陈伟','chenwei@example.com','user',1,NULL,0,NULL,'2026-11-08 15:48:36',0,NULL,'2026-10-12 09:05:00','2026-11-08 15:48:36'),(4,'it_mw7kdp43','$2a$10$JbjAh5wYt7yh/nqN0JqNa.LEd19HkRpL6Hnjdjtn2YU/kkhSF2a6S','联调临时用户','it_mw7kdp43@example.com','user',1,55,1,NULL,'2026-11-08 16:22:22',1,'2026-11-08 16:22:22','2026-11-08 16:22:20','2026-11-08 16:22:22'),(5,'it_mw7kl8yf','$2a$10$5A0MKHLlTdjaAeQEPRsV2OBCsyh6QVD1QS2.AcQw7kV/q/tIZERwi','联调临时用户','it_mw7kl8yf@example.com','user',1,55,1,NULL,'2026-11-08 16:28:14',1,'2026-11-08 16:28:14','2026-11-08 16:28:12','2026-11-08 16:28:14'),(6,'it_mw7knsod','$2a$10$P1t/ODpxj73S3L4MiesUrOc3FCsu8eybeOcQdrrE37bFRnc5PTpua','联调临时用户','it_mw7knsod@example.com','user',1,55,1,NULL,'2026-11-08 16:30:14',1,'2026-11-08 16:30:14','2026-11-08 16:30:11','2026-11-08 16:30:14');
/*!40000 ALTER TABLE `user` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `user_resume`
--

DROP TABLE IF EXISTS `user_resume`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!40101 SET character_set_client = utf8 */;
CREATE TABLE `user_resume` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '简历版本主键',
  `user_id` bigint(20) NOT NULL COMMENT '归属用户 ID（逻辑外键 → user.id）',
  `name` varchar(100) NOT NULL COMMENT '版本名称（同用户内允许重名）',
  `source_type` varchar(20) NOT NULL COMMENT '来源类型：upload=上传，generate=能力库生成，diagnose=诊断采纳合成',
  `status` varchar(20) NOT NULL DEFAULT 'ready' COMMENT '状态：parsing=解析中，ready=就绪，failed=解析失败（仅 upload 会经过 parsing）',
  `target_position` varchar(100) DEFAULT NULL COMMENT '目标岗位（生成/诊断合成时记录；上传版本可为空）',
  `content_json` mediumtext COMMENT '条目快照 JSON：[{entryId,order,title,text}]；诊断采纳合成的唯一定位依据',
  `content_md` mediumtext COMMENT '渲染后的 Markdown 正文；仅用于展示与导出，不参与精确替换',
  `file_path` varchar(255) DEFAULT NULL COMMENT '上传文件相对路径（仅 upload；UUID 命名；到期清理置 NULL，raw_text 保留）',
  `raw_text` mediumtext COMMENT '文件抽取原文（供"查看原文"溯源；清理任务不删除）',
  `sync_status` tinyint(1) NOT NULL DEFAULT '0' COMMENT '可同步标记：0=最新，1=能力库有更新可重新生成（创建时判定；新建版本不回溯旧版本）',
  `deleted` tinyint(1) NOT NULL DEFAULT '0' COMMENT '逻辑删除：0=正常，1=已删除（界面不提供恢复）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_resume_user_deleted_created` (`user_id`,`deleted`,`created_at`)
) ENGINE=InnoDB AUTO_INCREMENT=21 DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='简历版本表（事实域，M2 唯一写入）：条目快照双字段（content_json+content_md）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `user_resume`
--

LOCK TABLES `user_resume` WRITE;
/*!40000 ALTER TABLE `user_resume` DISABLE KEYS */;
INSERT INTO `user_resume` VALUES (1,2,'通用简历 v1','upload','ready',NULL,'[{\"entryId\":2,\"order\":1,\"title\":\"华中科技大学 · 计算机科学与技术 · 本科\",\"text\":\"2019.09-2023.06 就读于华中科技大学计算机科学与技术专业，本科，GPA 3.6/4.0。\"},{\"entryId\":5,\"order\":2,\"title\":\"校园二手交易平台\",\"text\":\"担任后端负责人，使用 Spring Boot + MySQL + Redis 实现商品发布、检索与订单流程，日均订单 300+，接口平均响应 80ms。\"},{\"entryId\":3,\"order\":3,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路开发，负责订单状态机与幂等改造，将重复下单率由 0.8% 降至 0.1%。\"},{\"entryId\":9,\"order\":4,\"title\":\"Java\",\"text\":\"熟练：Spring Boot、MyBatis-Plus、JUC 并发工具，使用年限 3 年。\"}]','# 演示用户\n\n## 教育背景\n华中科技大学 · 计算机科学与技术 · 本科（2019.09-2023.06，GPA 3.6/4.0）\n\n## 项目经历\n**校园二手交易平台**（后端负责人，2022.03-2022.06）\n- 使用 Spring Boot + MySQL + Redis 实现商品发布、检索与订单流程\n- 日均订单 300+，接口平均响应 80ms\n\n## 实习经历\n**字节跳动 · 后端开发实习生**\n- 负责订单状态机与幂等改造，重复下单率由 0.8% 降至 0.1%\n\n## 技能\n- Java：熟练，Spring Boot、MyBatis-Plus、JUC 并发工具，3 年','2026/10/9f2b1c34-6a1e-4c77-9b0d-2f5e6d1a8c33.pdf','演示用户 求职意向：Java 后端开发\n电话：13800000000 邮箱：demo@example.com\n教育背景：华中科技大学 计算机科学与技术 本科 2019.09-2023.06 GPA 3.6/4.0\n实习经历：字节跳动 后端开发实习生 2022.09-2023.03\n项目经历：校园二手交易平台 后端负责人 2022.03-2022.06\n技能：Java、Spring Boot、MySQL、Redis',0,0,'2026-10-20 11:30:00','2026-10-20 11:30:00'),(2,2,'字节跳动-后端开发工程师 定制版','generate','ready','后端开发工程师','[{\"entryId\":3,\"order\":1,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路开发，负责订单状态机与幂等改造，重复下单率由 0.8% 降至 0.1%。\"},{\"entryId\":7,\"order\":2,\"title\":\"高并发秒杀系统\",\"text\":\"完成库存预热、令牌桶限流、异步下单与订单状态补偿，压测峰值 1.2 万 QPS，超卖 0 单。\"},{\"entryId\":6,\"order\":3,\"title\":\"分布式任务调度系统\",\"text\":\"实现 Netty RPC 通信与 ZooKeeper 选主和任务分片，单集群 200 个执行器，调度延迟 P99 小于 200ms。\"},{\"entryId\":10,\"order\":4,\"title\":\"MySQL\",\"text\":\"熟悉：索引优化、事务隔离级别、explain 执行计划分析，使用年限 2 年。\"}]','# 演示用户\n\n## 求职意向\n后端开发工程师\n\n## 实习经历\n**字节跳动 · 后端开发实习生**（2022.09-2023.03）\n- 负责订单状态机与幂等改造，重复下单率由 0.8% 降至 0.1%\n\n## 项目经历\n**高并发秒杀系统**\n- 完成库存预热、令牌桶限流、异步下单与订单状态补偿，峰值 1.2 万 QPS\n\n**分布式任务调度系统**\n- 实现 Netty RPC 通信与 ZooKeeper 选主与任务分片，延迟 P99 小于 200ms\n\n## 技能\n- MySQL：熟悉索引优化与事务隔离级别，2 年',NULL,NULL,1,0,'2026-11-08 20:40:00','2026-11-08 20:40:00'),(3,3,'通用简历 v1','upload','ready',NULL,'[{\"entryId\":1,\"order\":1,\"title\":\"腾讯科技 · 后端开发实习生\",\"text\":\"参与游戏运营后台接口开发，负责活动配置与数据导出模块，日均调用量 200 万，导出耗时由 42s 优化至 6s。\"}]','# 陈伟\n\n## 实习经历\n**腾讯科技 · 后端开发实习生**（2022.07-2022.12）\n- 参与游戏运营后台的接口开发，负责活动配置与数据导出模块，日均调用量 200 万\n- 独立完成 3 个模块上线，导出任务耗时从 42s 优化到 6s','2026/10/1a7c9e52-3b48-4d21-8f66-7c9d0b2e4a15.docx','陈伟 求职意向：Java 后端开发\n电话：13900000000 邮箱：chenwei@example.com\n实习经历：腾讯科技 后端开发实习生 2022.07-2022.12\n技能：Java、Spring Boot、MySQL',0,0,'2026-10-12 10:35:00','2026-10-12 10:35:00'),(4,4,'联调生成简历','generate','ready','Java 后端开发工程师','[{\"entryId\":14,\"order\":1,\"title\":\"招聘数据平台 · 后端核心开发\",\"text\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\"},{\"entryId\":15,\"order\":2,\"title\":\"Java 后端开发\",\"text\":\"level：熟练；years：3\"}]','# 联调临时用户\n\n## 招聘数据平台 · 后端核心开发\n- 负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n',NULL,NULL,0,1,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(5,4,'integration-resume','upload','ready',NULL,NULL,NULL,'e2b29c13-3f53-4e75-a8d7-b2f7d3c119d6.txt','教育经历\n贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n\n项目经历\nAI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n\n技能\n熟悉 Java、Spring Boot、MySQL、Redis、Docker',0,1,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(6,4,'联调上传合成简历','upload','ready','Java 后端开发工程师','[{\"entryId\":14,\"order\":1,\"text\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\",\"title\":\"招聘数据平台 · 后端核心开发\"},{\"entryId\":15,\"order\":2,\"text\":\"level：熟练；years：3\",\"title\":\"Java 后端开发\"},{\"entryId\":17,\"order\":3,\"text\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\",\"title\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\"},{\"entryId\":18,\"order\":4,\"text\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\",\"title\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\"},{\"entryId\":19,\"order\":5,\"text\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\",\"title\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\"}]','# 联调临时用户\n\n## 求职意向\nJava 后端开发工程师\n\n## 招聘数据平台 · 后端核心开发\n- 负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n## 教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n- 教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n\n## 项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n- 项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n\n## 技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\n- 技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\n\n',NULL,'教育经历\n贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n\n项目经历\nAI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n\n技能\n熟悉 Java、Spring Boot、MySQL、Redis、Docker',0,1,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(7,4,'联调待删除简历','generate','ready','Java 后端开发工程师','[{\"entryId\":14,\"order\":1,\"title\":\"招聘数据平台 · 后端核心开发\",\"text\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\"},{\"entryId\":15,\"order\":2,\"title\":\"Java 后端开发\",\"text\":\"level：熟练；years：3\"}]','# 联调临时用户\n\n## 招聘数据平台 · 后端核心开发\n- 负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n',NULL,NULL,0,1,'2026-11-08 16:22:21','2026-11-08 16:22:21'),(8,4,'联调诊断优化简历','diagnose','ready','Java 后端开发工程师','[{\"entryId\":14,\"order\":1,\"title\":\"招聘数据平台 · 后端核心开发\",\"text\":\"主导投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\"},{\"entryId\":15,\"order\":2,\"title\":\"Java 后端开发\",\"text\":\"level：熟练；years：3\"}]','# 联调临时用户\n\n## 求职意向\nJava 后端开发工程师\n\n## 招聘数据平台 · 后端核心开发\n- 主导投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n',NULL,NULL,0,1,'2026-11-08 16:22:21','2026-11-08 16:22:22'),(9,5,'联调生成简历','generate','ready','Java 后端开发工程师','[{\"entryId\":20,\"order\":1,\"title\":\"招聘数据平台 · 后端核心开发\",\"text\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\"},{\"entryId\":21,\"order\":2,\"title\":\"Java 后端开发\",\"text\":\"level：熟练；years：3\"}]','# 联调临时用户\n\n## 招聘数据平台 · 后端核心开发\n- 负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n',NULL,NULL,0,1,'2026-11-08 16:28:12','2026-11-08 16:28:13'),(10,5,'integration-resume','upload','ready',NULL,NULL,NULL,'fff2175a-57e4-472b-9251-384a2f739894.txt','教育经历\n贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n\n项目经历\nAI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n\n技能\n熟悉 Java、Spring Boot、MySQL、Redis、Docker',0,1,'2026-11-08 16:28:12','2026-11-08 16:28:13'),(11,5,'联调上传合成简历','upload','ready','Java 后端开发工程师','[{\"entryId\":20,\"order\":1,\"text\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\",\"title\":\"招聘数据平台 · 后端核心开发\"},{\"entryId\":21,\"order\":2,\"text\":\"level：熟练；years：3\",\"title\":\"Java 后端开发\"},{\"entryId\":23,\"order\":3,\"text\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\",\"title\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\"},{\"entryId\":24,\"order\":4,\"text\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\",\"title\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\"},{\"entryId\":25,\"order\":5,\"text\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\",\"title\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\"}]','# 联调临时用户\n\n## 求职意向\nJava 后端开发工程师\n\n## 招聘数据平台 · 后端核心开发\n- 负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n## 教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n- 教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n\n## 项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n- 项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n\n## 技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\n- 技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\n\n',NULL,'教育经历\n贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n\n项目经历\nAI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n\n技能\n熟悉 Java、Spring Boot、MySQL、Redis、Docker',0,1,'2026-11-08 16:28:13','2026-11-08 16:28:13'),(12,5,'联调待删除简历','generate','ready','Java 后端开发工程师','[{\"entryId\":20,\"order\":1,\"title\":\"招聘数据平台 · 后端核心开发\",\"text\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\"},{\"entryId\":21,\"order\":2,\"title\":\"Java 后端开发\",\"text\":\"level：熟练；years：3\"}]','# 联调临时用户\n\n## 招聘数据平台 · 后端核心开发\n- 负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n',NULL,NULL,0,1,'2026-11-08 16:28:13','2026-11-08 16:28:12'),(13,5,'联调诊断优化简历','diagnose','ready','Java 后端开发工程师','[{\"entryId\":20,\"order\":1,\"title\":\"招聘数据平台 · 后端核心开发\",\"text\":\"主导投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\"},{\"entryId\":21,\"order\":2,\"title\":\"Java 后端开发\",\"text\":\"level：熟练；years：3\"}]','# 联调临时用户\n\n## 求职意向\nJava 后端开发工程师\n\n## 招聘数据平台 · 后端核心开发\n- 主导投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n',NULL,NULL,0,1,'2026-11-08 16:28:13','2026-11-08 16:28:13'),(14,6,'联调生成简历','generate','ready','Java 后端开发工程师','[{\"entryId\":26,\"order\":1,\"title\":\"招聘数据平台 · 后端核心开发\",\"text\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\"},{\"entryId\":27,\"order\":2,\"title\":\"Java 后端开发\",\"text\":\"level：熟练；years：3\"}]','# 联调临时用户\n\n## 招聘数据平台 · 后端核心开发\n- 负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n',NULL,NULL,0,1,'2026-11-08 16:30:12','2026-11-08 16:30:13'),(15,6,'integration-resume','upload','ready',NULL,NULL,NULL,'51398229-45c0-42ca-98c1-182526e148d5.txt','教育经历\n贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n\n项目经历\nAI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n\n技能\n熟悉 Java、Spring Boot、MySQL、Redis、Docker',0,1,'2026-11-08 16:30:12','2026-11-08 16:30:13'),(16,6,'联调上传合成简历','upload','ready','Java 后端开发工程师','[{\"entryId\":26,\"title\":\"招聘数据平台 · 后端核心开发\",\"text\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\",\"order\":1},{\"entryId\":27,\"title\":\"Java 后端开发\",\"text\":\"level：熟练；years：3\",\"order\":2},{\"entryId\":29,\"title\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\",\"text\":\"教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\",\"order\":3},{\"entryId\":30,\"title\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\",\"text\":\"项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\",\"order\":4},{\"entryId\":31,\"title\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\",\"text\":\"技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\",\"order\":5}]','# 联调临时用户\n\n## 求职意向\nJava 后端开发工程师\n\n## 招聘数据平台 · 后端核心开发\n- 负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n## 教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n- 教育经历 贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n\n## 项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n- 项目经历 AI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n\n## 技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\n- 技能 熟悉 Java、Spring Boot、MySQL、Redis、Docker\n\n',NULL,'教育经历\n贵州大学 计算机科学与技术 本科 2022-2026 GPA 3.8\n\n项目经历\nAI 求职助手 后端负责人 使用 Spring Boot、MySQL、Redis 支撑 3000 QPS\n\n技能\n熟悉 Java、Spring Boot、MySQL、Redis、Docker',0,1,'2026-11-08 16:30:12','2026-11-08 16:30:13'),(17,6,'联调待删除简历','generate','ready','Java 后端开发工程师','[{\"entryId\":26,\"order\":1,\"title\":\"招聘数据平台 · 后端核心开发\",\"text\":\"负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\"},{\"entryId\":27,\"order\":2,\"title\":\"Java 后端开发\",\"text\":\"level：熟练；years：3\"}]','# 联调临时用户\n\n## 招聘数据平台 · 后端核心开发\n- 负责投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n',NULL,NULL,0,1,'2026-11-08 16:30:12','2026-11-08 16:30:12'),(18,6,'联调诊断优化简历','diagnose','ready','Java 后端开发工程师','[{\"entryId\":26,\"order\":1,\"title\":\"招聘数据平台 · 后端核心开发\",\"text\":\"主导投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\"},{\"entryId\":27,\"order\":2,\"title\":\"Java 后端开发\",\"text\":\"level：熟练；years：3\"}]','# 联调临时用户\n\n## 求职意向\nJava 后端开发工程师\n\n## 招聘数据平台 · 后端核心开发\n- 主导投递与诊断接口设计，支撑 3200 QPS，接口耗时下降 45%。\n\n## Java 后端开发\n- level：熟练；years：3\n\n',NULL,NULL,0,1,'2026-11-08 16:30:13','2026-11-08 16:30:13'),(19,2,'d','generate','ready',NULL,'[{\"entryId\":2,\"order\":1,\"title\":\"华中科技大学 · 计算机科学与技术 · 本科\",\"text\":\"school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\"},{\"entryId\":3,\"order\":2,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\"},{\"entryId\":5,\"order\":3,\"title\":\"校园二手交易平台\",\"text\":\"设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\"},{\"entryId\":9,\"order\":4,\"title\":\"Java\",\"text\":\"level：熟练；years：3\"},{\"entryId\":10,\"order\":5,\"title\":\"MySQL\",\"text\":\"level：熟悉；years：2\"},{\"entryId\":11,\"order\":6,\"title\":\"软件设计师（中级）\",\"text\":\"level：国家级中级；date：2022.05\"}]','# 演示用户\n\n## 华中科技大学 · 计算机科学与技术 · 本科\n- school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\n\n## 字节跳动 · 后端开发实习生\n- 参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\n\n## 校园二手交易平台\n- 设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\n\n## Java\n- level：熟练；years：3\n\n## MySQL\n- level：熟悉；years：2\n\n## 软件设计师（中级）\n- level：国家级中级；date：2022.05\n\n',NULL,NULL,0,0,'2026-11-08 16:39:46','2026-11-08 16:39:46'),(20,2,'字节跳动 · 后端开发工程师 · 优化版','diagnose','ready','字节跳动 · 后端开发工程师','[{\"entryId\":2,\"order\":1,\"title\":\"华中科技大学 · 计算机科学与技术 · 本科\",\"text\":\"school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\"},{\"entryId\":3,\"order\":2,\"title\":\"字节跳动 · 后端开发实习生\",\"text\":\"参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\"},{\"entryId\":5,\"order\":3,\"title\":\"校园二手交易平台\",\"text\":\"设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\"},{\"entryId\":9,\"order\":4,\"title\":\"Java\",\"text\":\"level：熟练；years：3\"},{\"entryId\":10,\"order\":5,\"title\":\"MySQL\",\"text\":\"主导level：熟悉；years：2\"},{\"entryId\":11,\"order\":6,\"title\":\"软件设计师（中级）\",\"text\":\"主导level：国家级中级；date：2022.05\"}]','# 演示用户\n\n## 求职意向\n字节跳动 · 后端开发工程师\n\n## 华中科技大学 · 计算机科学与技术 · 本科\n- school：华中科技大学；major：计算机科学与技术；degree：本科；period：2019.09-2023.06；gpa：3.6/4.0\n\n## 字节跳动 · 后端开发实习生\n- 参与电商交易链路的订单模块开发，承担状态机改造与幂等设计。\n\n## 校园二手交易平台\n- 设计商品发布、检索与订单流程，实现基于 Redis 的热点商品缓存与分布式锁。\n\n## Java\n- level：熟练；years：3\n\n## MySQL\n- 主导level：熟悉；years：2\n\n## 软件设计师（中级）\n- 主导level：国家级中级；date：2022.05\n\n',NULL,NULL,0,0,'2026-11-08 16:40:55','2026-11-08 16:40:55');
/*!40000 ALTER TABLE `user_resume` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Dumping routines for database 'ai_jobs'
--
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-11-08 19:24:59
