package com.qznu.jobhelper.delivery.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qznu.jobhelper.common.exception.BizException;
import com.qznu.jobhelper.common.exception.ForbiddenException;
import com.qznu.jobhelper.common.util.JsonUtils;
import com.qznu.jobhelper.delivery.dto.CreateDeliveryRequest;
import com.qznu.jobhelper.delivery.dto.DeliveryStatusRequest;
import com.qznu.jobhelper.delivery.dto.ParseJobDescriptionRequest;
import com.qznu.jobhelper.delivery.dto.UpdateDeliveryRequest;
import com.qznu.jobhelper.delivery.entity.DeliveryRecord;
import com.qznu.jobhelper.delivery.entity.JobTarget;
import com.qznu.jobhelper.delivery.mapper.DeliveryRecordMapper;
import com.qznu.jobhelper.delivery.mapper.JobTargetMapper;
import com.qznu.jobhelper.interview.entity.MockInterviewRecord;
import com.qznu.jobhelper.interview.mapper.MockInterviewRecordMapper;
import com.qznu.jobhelper.support.quota.QuotaService;
import com.qznu.jobhelper.task.AiGateway;
import com.qznu.jobhelper.task.AiJsonParser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 投递看板业务服务。
 *
 * <p>投递表和岗位目标表分开存储：岗位目标承载“公司 + 岗位 + JD”这种可复用的
 * 事实，投递记录承载用户针对某个岗位的一次求职过程。这样从投递发起诊断或模拟
 * 面试时，可以稳定引用同一份岗位上下文。</p>
 */
@Slf4j
@Service
public class DeliveryService {

    /** 六态迁移矩阵与冻结设计要求一致，不能由数据库配置动态改变。 */
    private static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "pending", Set.of("applied", "rejected"),
            "applied", Set.of("exam", "rejected"),
            "exam", Set.of("interview", "rejected"),
            "interview", Set.of("exam", "offer", "rejected"),
            "offer", Set.of(),
            "rejected", Set.of()
    );

    private static final Set<String> STATUSES = Set.of(
            "pending", "applied", "exam", "interview", "offer", "rejected");

    private static final List<String> KNOWN_SKILLS = List.of(
            "Java", "Spring Boot", "Spring Cloud", "MyBatis", "MySQL", "Redis",
            "Kafka", "RocketMQ", "RabbitMQ", "Go", "Python", "Vue", "JavaScript",
            "Docker", "Kubernetes", "Linux", "JVM", "JUC", "Netty", "ZooKeeper",
            "分布式系统", "幂等", "分库分表");

    private static final Pattern DATE_PATTERN = Pattern.compile(
            "(20\\d{2})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?");

    private final DeliveryRecordMapper deliveryMapper;
    private final JobTargetMapper jobTargetMapper;
    private final MockInterviewRecordMapper interviewMapper;
    private final QuotaService quotaService;
    private final AiGateway aiGateway;
    private final AiJsonParser aiJsonParser;
    private final JsonUtils jsonUtils;
    private final Clock clock;

    /**
     * 投递看板服务。
     *
     * <p>状态机、岗位目标和面试摘要都在这里统一编排；AI 解析只作为
     * 可选输入增强，失败时仍可使用本地规则保证台账可用。</p>
     */
    public DeliveryService(DeliveryRecordMapper deliveryMapper,
                           JobTargetMapper jobTargetMapper,
                           MockInterviewRecordMapper interviewMapper,
                           QuotaService quotaService,
                           AiGateway aiGateway,
                           AiJsonParser aiJsonParser,
                           JsonUtils jsonUtils,
                           Clock clock) {
        this.deliveryMapper = deliveryMapper;
        this.jobTargetMapper = jobTargetMapper;
        this.interviewMapper = interviewMapper;
        this.quotaService = quotaService;
        this.aiGateway = aiGateway;
        this.aiJsonParser = aiJsonParser;
        this.jsonUtils = jsonUtils;
        this.clock = clock;
    }

    /** 用户看板一次性返回列表与统计，避免前端为了六列计数再发六次请求。 */
    public Map<String, Object> list(Long userId) {
        List<DeliveryRecord> records = deliveryMapper.selectList(
                new LambdaQueryWrapper<DeliveryRecord>()
                        .eq(DeliveryRecord::getUserId, userId)
                        .orderByDesc(DeliveryRecord::getUpdatedAt)
                        .orderByDesc(DeliveryRecord::getId));
        List<Map<String, Object>> projected = records.stream()
                .map(record -> toData(record, latestInterviewRecord(record.getId()), true))
                .toList();

        Map<String, Long> counts = new LinkedHashMap<>();
        for (String status : List.of("pending", "applied", "exam", "interview", "offer", "rejected")) {
            counts.put(status, records.stream().filter(row -> status.equals(row.getStatus())).count());
        }
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("deliveryTotal", records.size());
        stats.put("statusCounts", counts);
        stats.put("interviewConversionRate", conversionRate(records));

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("records", projected);
        data.put("stats", stats);
        return data;
    }

    /** 查询单条投递，详情页会额外返回 JD 原文和最近面试记录。 */
    public Map<String, Object> get(Long userId, Long id) {
        DeliveryRecord record = requireOwned(userId, id);
        return toData(record, latestInterviewRecord(id), true);
    }

    /**
     * 新建投递与岗位目标写入同一事务。岗位目标采用“用户 + 公司 + 岗位”唯一键，
     * 所以同一岗位再次投递时只刷新 JD，不制造重复岗位。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Long userId, CreateDeliveryRequest request) {
        String status = normalizeStatus(request.status(), true);
        LocalDateTime now = LocalDateTime.now(clock);
        JobTarget target = upsertTarget(userId, request.company(), request.position(),
                request.jdRaw(), now);

        DeliveryRecord record = new DeliveryRecord();
        record.setUserId(userId);
        record.setJobTargetId(target.getId());
        record.setStatus(status);
        record.setDeliveryDate(request.deliveryDate());
        record.setExamTime(request.examTime());
        record.setInterviewTime(request.interviewTime());
        record.setDeadline(request.deadline());
        record.setSkillReq(blankToNull(request.skillReq()));
        record.setRemark(blankToNull(request.remark()));
        record.setStatusHistory(jsonUtils.write(List.of(historyItem(
                "pending", status, now))));
        record.setDeleted(0);
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        deliveryMapper.insert(record);
        return toData(record, null, true);
    }

    /**
     * 编辑投递。状态字段若发生变化，必须仍然走六态矩阵，不能在编辑接口绕过状态机。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Long userId, UpdateDeliveryRequest request) {
        DeliveryRecord record = requireOwned(userId, request.id());
        /*
         * status 未出现表示保持原状态；出现但为 null 是非法请求。
         * 同当前状态也必须走成功 no-op，不能落入状态迁移矩阵的对角线。
         */
        String nextStatus;
        if (!request.statusPresent()) {
            nextStatus = record.getStatus();
        } else if (request.status() == null) {
            throw BizException.badRequest("status字段不能为null");
        } else {
            nextStatus = normalizeStatus(request.status(), false);
        }
        if (!nextStatus.equals(record.getStatus())) {
            assertCanTransit(record.getStatus(), nextStatus);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        JobTarget currentTarget = jobTargetMapper.selectById(record.getJobTargetId());
        if (currentTarget == null || !currentTarget.getUserId().equals(userId)) {
            throw ForbiddenException.forbidden();
        }
        JobTarget target = resolveUpdateTarget(
                userId, currentTarget, request.company(), request.position(),
                request.jdRaw(), now);
        if (!Objects.equals(target.getId(), record.getJobTargetId())) {
            record.setJobTargetId(target.getId());
        }

        if (!nextStatus.equals(record.getStatus())) {
            appendHistory(record, nextStatus, now);
        }
        record.setStatus(nextStatus);
        record.setDeliveryDate(request.deliveryDate());
        record.setExamTime(request.examTime());
        record.setInterviewTime(request.interviewTime());
        record.setDeadline(request.deadline());
        record.setSkillReq(blankToNull(request.skillReq()));
        record.setRemark(blankToNull(request.remark()));
        record.setUpdatedAt(now);
        deliveryMapper.updateById(record);
        return toData(record, latestInterviewRecord(record.getId()), true);
    }

    /** 逻辑删除是幂等操作；重复删除仍返回成功，不向调用方暴露内部行状态。 */
    public void delete(Long userId, Long id) {
        DeliveryRecord record = deliveryMapper.selectAnyById(id);
        if (record == null) {
            throw BizException.notFound("投递记录不存在");
        }
        if (!record.getUserId().equals(userId)) {
            throw ForbiddenException.forbidden();
        }
        if (Integer.valueOf(1).equals(record.getDeleted())) {
            return;
        }
        if (deliveryMapper.deleteById(id) > 0) {
            return;
        }
        /*
         * 并发删除可能让两个请求同时通过预读：后到请求影响 0 行。
         * 重新读取原始行确认结果，已删除时仍按成功 no-op 返回，避免误报 500。
         */
        DeliveryRecord latest = deliveryMapper.selectAnyById(id);
        if (latest == null) {
            throw BizException.notFound("投递记录不存在");
        }
        if (!latest.getUserId().equals(userId)) {
            throw ForbiddenException.forbidden();
        }
        if (!Integer.valueOf(1).equals(latest.getDeleted())) {
            throw new IllegalStateException("投递记录删除失败");
        }
    }

    /**
     * 显式状态迁移。
     *
     * <p>只允许 TRANSITIONS 矩阵中的有向边；成功后把 from/to 和时间追加到
     * status_history，前端据此展示流转轨迹。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long userId, Long id, DeliveryStatusRequest request) {
        DeliveryRecord record = requireOwned(userId, id);
        String target = normalizeStatus(request.status(), false);
        if (target.equals(record.getStatus())) {
            return;
        }
        assertCanTransit(record.getStatus(), target);
        appendHistory(record, target, LocalDateTime.now(clock));
        record.setStatus(target);
        record.setUpdatedAt(LocalDateTime.now(clock));
        deliveryMapper.updateById(record);
    }

    /**
     * 同步解析 JD。
     *
     * <p>真实模型必须返回可校验的 JSON；只要公司、岗位、技能三个核心字段
     * 不完整，就丢弃整份模型结果并回退到本地规则。这样页面拿到的永远是稳定的
     * 结构化字段，而不是把模型幻觉直接写进岗位目标表。</p>
     */
    public Map<String, Object> parseJobDescription(Long userId, ParseJobDescriptionRequest request) {
        String jd = request.jdRaw().trim();
        String operationId = "jd_parse:" + userId + ":" + UUID.randomUUID();
        quotaService.deduct(userId, operationId, "jd_parse");
        ParsedJd parsed = null;
        try {
            AiGateway.AiResponse response = aiGateway.chat(userId, "jd_parse",
                    "你是招聘信息解析器。只输出 JSON 对象，格式为："
                            + "{\"company\":\"公司名\",\"position\":\"岗位名\","
                            + "\"skills\":[\"技能1\",\"技能2\"],"
                            + "\"highlights\":[\"亮点1\",\"亮点2\"],"
                            + "\"deadline\":\"yyyy-MM-dd 或 null\"}。"
                            + "不要输出解释。company、position 不能为空；"
                            + "skills 至少一项；highlights 最多 5 项。"
                            + "\nJD 原文：\n" + jd,
                    operationId);
            if (!response.degraded()) {
                parsed = aiJsonParser.readObject(response.text())
                        .flatMap(root -> normalizeAiJd(root, jd))
                        .orElse(null);
            }
        } catch (RuntimeException exception) {
            quotaService.refund(userId, operationId, "jd_parse");
            log.warn("JD 解析失败，已退还配额 operationId={}", operationId, exception);
            throw BizException.business("JD解析失败，配额已退还");
        }

        ParsedJd finalJd = parsed == null ? localParsedJd(jd) : parsed;
        String company = finalJd.company();
        String position = finalJd.position();
        String skills = String.join(",", finalJd.skills());
        List<String> highlights = finalJd.highlights();
        LocalDate deadline = finalJd.deadline();
        LocalDateTime now = LocalDateTime.now(clock);
        JobTarget target = upsertTarget(userId, company, position, jd, now);
        target.setSkills(blankToNull(skills));
        target.setHighlights(jsonUtils.write(highlights));
        // deadline 是 AI 从 JD 解析出的原始值，只在本接口写入目标岗位。
        target.setDeadline(deadline);
        target.setUpdatedAt(now);
        jobTargetMapper.updateById(target);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("jobTargetId", target.getId());
        data.put("company", target.getCompany());
        data.put("position", target.getPosition());
        data.put("skills", target.getSkills());
        data.put("highlights", highlights);
        data.put("deadline", target.getDeadline());
        return data;
    }

    /**
     * 派生待办不落表：笔试/面试窗口为未来 24 小时，截止日期包含今天至今天后 3 天。
     */
    public List<Map<String, Object>> todo(Long userId) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime end = now.plusHours(24);
        LocalDate today = now.toLocalDate();
        LocalDate deadlineEnd = today.plusDays(3);
        List<DeliveryRecord> records = deliveryMapper.selectList(
                new LambdaQueryWrapper<DeliveryRecord>()
                        .eq(DeliveryRecord::getUserId, userId)
                        .notIn(DeliveryRecord::getStatus, "offer", "rejected"));
        List<Map<String, Object>> result = new ArrayList<>();
        for (DeliveryRecord record : records) {
            JobTarget target = jobTargetMapper.selectById(record.getJobTargetId());
            if (target == null) {
                continue;
            }
            if (inWindow(record.getExamTime(), now, end)) {
                result.add(todoItem("exam", record, target, record.getExamTime(), now));
            }
            if (inWindow(record.getInterviewTime(), now, end)) {
                result.add(todoItem("interview", record, target, record.getInterviewTime(), now));
            }
            if (record.getDeadline() != null
                    && !record.getDeadline().isBefore(today)
                    && !record.getDeadline().isAfter(deadlineEnd)) {
                result.add(todoItem("deadline", record, target,
                        record.getDeadline().atTime(LocalTime.of(23, 59, 59)), now));
            }
        }
        result.sort(Comparator
                .comparing((Map<String, Object> item) -> (LocalDateTime) item.get("sortTime"))
                .thenComparingInt(item -> switch (String.valueOf(item.get("type"))) {
                    case "exam" -> 1;
                    case "interview" -> 2;
                    default -> 3;
                })
                .thenComparingLong(item -> ((Number) item.get("recordId")).longValue()));
        result.forEach(item -> item.remove("sortTime"));
        return result;
    }

    /** 投递记录的统一归属校验：不存在返回 404，不属于本人返回 403。 */
    public DeliveryRecord requireOwned(Long userId, Long id) {
        DeliveryRecord record = deliveryMapper.selectById(id);
        if (record == null) {
            throw BizException.notFound("投递记录不存在");
        }
        if (!record.getUserId().equals(userId)) {
            throw ForbiddenException.forbidden();
        }
        return record;
    }

    /**
     * 按“用户 + 公司 + 岗位”获取或创建岗位目标。
     *
     * <p>同一用户重复投递同一岗位时复用目标记录；JD 原文发生变化时，
     * 旧解析出的技能、亮点和截止日期必须一并清空，防止它们继续对应旧 JD。
     * 并发首次创建触发唯一键冲突时回读已有记录，保证操作幂等。</p>
     *
     * @param userId   所属用户
     * @param company  公司名称
     * @param position 岗位名称
     * @param jdRaw    原始 JD，可为空
     * @param now      本次操作时间
     * @return 已持久化的岗位目标
     */
    private JobTarget upsertTarget(Long userId, String company, String position,
                                   String jdRaw, LocalDateTime now) {
        String cleanCompany = trim(company);
        String cleanPosition = trim(position);
        if (cleanCompany.isBlank() || cleanPosition.isBlank()) {
            throw BizException.badRequest("公司名称和岗位名称不能为空");
        }
        JobTarget existing = jobTargetMapper.selectOne(
                new LambdaQueryWrapper<JobTarget>()
                        .eq(JobTarget::getUserId, userId)
                        .eq(JobTarget::getCompany, cleanCompany)
                        .eq(JobTarget::getPosition, cleanPosition)
                        .last("LIMIT 1"));
        if (existing != null) {
            String cleanJd = blankToNull(jdRaw);
            if (cleanJd != null && !cleanJd.equals(blankToNull(existing.getJdRaw()))) {
                existing.setJdRaw(cleanJd);
                // JD 原文已更换，旧的技能、亮点和解析截止时间不能再对应新原文。
                existing.setSkills(null);
                existing.setHighlights(null);
                existing.setDeadline(null);
            }
            existing.setUpdatedAt(now);
            jobTargetMapper.updateById(existing);
            return existing;
        }
        JobTarget target = new JobTarget();
        target.setUserId(userId);
        target.setCompany(cleanCompany);
        target.setPosition(cleanPosition);
        target.setJdRaw(blankToNull(jdRaw));
        target.setDeadline(null);
        target.setSkills(null);
        target.setHighlights(null);
        target.setCreatedAt(now);
        target.setUpdatedAt(now);
        try {
            jobTargetMapper.insert(target);
            return target;
        } catch (DuplicateKeyException exception) {
            // 并发首次投递可能同时创建岗位目标，唯一键冲突后回读即可保证幂等。
            JobTarget concurrent = jobTargetMapper.selectOne(
                    new LambdaQueryWrapper<JobTarget>()
                            .eq(JobTarget::getUserId, userId)
                            .eq(JobTarget::getCompany, cleanCompany)
                            .eq(JobTarget::getPosition, cleanPosition)
                            .last("LIMIT 1"));
            if (concurrent == null) {
                throw exception;
            }
            return concurrent;
        }
    }

    /**
     * 编辑投递时解析最终岗位目标。
     *
     * <p>公司或岗位变化时不能原地改写旧目标，否则同一旧目标下的其他投递会被串改。
     * 普通编辑只更新 JD 原文；skills/highlights/deadline 只由 JD 解析接口产生。</p>
     */
    private JobTarget resolveUpdateTarget(Long userId, JobTarget current,
                                          String company, String position,
                                          String jdRaw, LocalDateTime now) {
        String cleanCompany = trim(company);
        String cleanPosition = trim(position);
        if (cleanCompany.isBlank() || cleanPosition.isBlank()) {
            throw BizException.badRequest("公司名称和岗位名称不能为空");
        }

        boolean identityChanged = !cleanCompany.equals(current.getCompany())
                || !cleanPosition.equals(current.getPosition());
        JobTarget target = current;
        if (identityChanged) {
            target = jobTargetMapper.selectOne(new LambdaQueryWrapper<JobTarget>()
                    .eq(JobTarget::getUserId, userId)
                    .eq(JobTarget::getCompany, cleanCompany)
                    .eq(JobTarget::getPosition, cleanPosition)
                    .last("LIMIT 1"));
            if (target == null) {
                target = new JobTarget();
                target.setUserId(userId);
                target.setCompany(cleanCompany);
                target.setPosition(cleanPosition);
                target.setJdRaw(null);
                target.setSkills(null);
                target.setHighlights(null);
                target.setDeadline(null);
                target.setCreatedAt(now);
                target.setUpdatedAt(now);
                try {
                    jobTargetMapper.insert(target);
                } catch (DuplicateKeyException exception) {
                    target = jobTargetMapper.selectOne(new LambdaQueryWrapper<JobTarget>()
                            .eq(JobTarget::getUserId, userId)
                            .eq(JobTarget::getCompany, cleanCompany)
                            .eq(JobTarget::getPosition, cleanPosition)
                            .last("LIMIT 1"));
                    if (target == null) {
                        throw exception;
                    }
                }
            }
        }

        String newJd = blankToNull(jdRaw);
        boolean jdChanged = !Objects.equals(blankToNull(target.getJdRaw()), newJd);
        target.setCompany(cleanCompany);
        target.setPosition(cleanPosition);
        target.setJdRaw(newJd);
        if (jdChanged || newJd == null) {
            target.setSkills(null);
            target.setHighlights(null);
            target.setDeadline(null);
        }
        target.setUpdatedAt(now);
        jobTargetMapper.updateById(target);
        return target;
    }

    /**
     * 把投递实体组装为接口响应。
     *
     * <p>岗位信息来自 job_target，避免每次编辑投递时复制公司/岗位；
     * includeJd 控制列表响应是否携带大字段 JD，减少看板流量。</p>
     *
     * @param record     投递记录
     * @param interview  最近一场面试，可为空
     * @param includeJd  是否返回 JD 原文
     * @return 可直接序列化的字段集合
     */
    private Map<String, Object> toData(DeliveryRecord record, MockInterviewRecord interview,
                                       boolean includeJd) {
        JobTarget target = jobTargetMapper.selectById(record.getJobTargetId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", record.getId());
        data.put("company", target == null ? "" : target.getCompany());
        data.put("position", target == null ? "" : target.getPosition());
        data.put("jdRaw", includeJd && target != null ? target.getJdRaw() : null);
        data.put("deliveryDate", record.getDeliveryDate());
        data.put("status", record.getStatus());
        data.put("examTime", record.getExamTime());
        data.put("interviewTime", record.getInterviewTime());
        data.put("skillReq", record.getSkillReq());
        data.put("deadline", record.getDeadline());
        data.put("remark", record.getRemark());
        data.put("statusHistory", jsonUtils.readList(record.getStatusHistory()));
        data.put("interviewSummary", interview == null ? null : Map.of(
                "id", interview.getId(),
                "status", interview.getStatus(),
                "archived", Integer.valueOf(1).equals(interview.getArchived()),
                "progressIndex", interview.getProgressIndex() == null ? 0 : interview.getProgressIndex(),
                "totalQuestions", jsonUtils.readList(interview.getQuestionsJson()).size()
        ));
        data.put("createdAt", record.getCreatedAt());
        data.put("updatedAt", record.getUpdatedAt());
        return data;
    }

    /**
     * 查询某条投递最近创建的模拟面试，用于卡片上的进度提示。
     *
     * @param deliveryId 投递主键
     * @return 最近一场面试；没有时返回 null
     */
    private MockInterviewRecord latestInterviewRecord(Long deliveryId) {
        return interviewMapper.selectOne(new LambdaQueryWrapper<MockInterviewRecord>()
                .eq(MockInterviewRecord::getDeliveryId, deliveryId)
                .orderByDesc(MockInterviewRecord::getCreatedAt)
                .last("LIMIT 1"));
    }

    /**
     * 根据状态历史计算面试转化率。
     *
     * <p>分母是曾经进入 applied/exam/interview/offer 的投递数，分子是曾经
     * 到达 interview/offer 的投递数；只统计历史，不能仅看当前状态，否则
     * 已结束记录会丢失曾经的面试事实。</p>
     *
     * @param records 当前用户的全部投递
     * @return 百分比数值；没有有效分母时返回 null
     */
    private BigDecimal conversionRate(List<DeliveryRecord> records) {
        long denominator = 0;
        long numerator = 0;
        for (DeliveryRecord record : records) {
            List<Map<String, Object>> history = jsonUtils.readList(record.getStatusHistory());
            boolean applied = history.stream().anyMatch(item ->
                    Set.of("applied", "exam", "interview", "offer")
                            .contains(String.valueOf(item.get("to"))));
            boolean interviewed = history.stream().anyMatch(item ->
                    Set.of("interview", "offer").contains(String.valueOf(item.get("to"))));
            if (applied) {
                denominator++;
            }
            if (interviewed) {
                numerator++;
            }
        }
        if (denominator == 0) {
            return null;
        }
        return BigDecimal.valueOf(numerator * 100)
                .divide(BigDecimal.valueOf(denominator), 1, RoundingMode.HALF_UP);
    }

    /**
     * 校验状态机是否允许本次有向迁移。
     *
     * @param from 当前状态
     * @param to   目标状态
     * @throws BizException 状态非法或迁移不在白名单时抛出
     */
    private void assertCanTransit(String from, String to) {
        if (!STATUSES.contains(from) || !STATUSES.contains(to)) {
            throw BizException.badRequest("投递状态不合法");
        }
        if (!TRANSITIONS.getOrDefault(from, Set.of()).contains(to)) {
            throw BizException.badRequest("不允许从" + from + "直接到" + to);
        }
    }

    /**
     * 在投递记录的状态历史中追加一条流转事件。
     *
     * @param record 待更新记录
     * @param target 目标状态
     * @param now    流转时间
     */
    private void appendHistory(DeliveryRecord record, String target, LocalDateTime now) {
        List<Map<String, Object>> history = new ArrayList<>(
                jsonUtils.readList(record.getStatusHistory()));
        history.add(historyItem(record.getStatus(), target, now));
        record.setStatusHistory(jsonUtils.write(history));
    }

    private Map<String, Object> historyItem(String from, String to, LocalDateTime now) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("from", from);
        item.put("to", to);
        item.put("changedAt", now);
        return item;
    }

    /**
     * 规范化创建或更新时的状态输入。
     *
     * <p>创建时缺省为 pending；更新时是否允许清空状态由调用方通过 create
     * 参数决定，但最终值都必须落在六态白名单内。</p>
     *
     * @param status 原始状态
     * @param create 是否为创建流程
     * @return 规范化后的状态
     */
    private String normalizeStatus(String status, boolean create) {
        if (status == null || status.isBlank()) {
            return create ? "pending" : "pending";
        }
        String cleaned = status.trim().toLowerCase(Locale.ROOT);
        if (!STATUSES.contains(cleaned)) {
            throw BizException.badRequest("投递状态不合法");
        }
        return cleaned;
    }

    /**
     * 从“公司：xxx”字段或 JD 首行提取公司名。
     *
     * @param jd 原始 JD
     * @return 不超过 100 字的公司名，无法识别时返回保守占位
     */
    private String extractCompany(String jd) {
        Matcher matcher = Pattern.compile("(?:公司|企业)(?:名称)?[：:]\\s*([^\\n，,；;]{1,100})").matcher(jd);
        if (matcher.find()) {
            return trim(matcher.group(1));
        }
        String first = jd.lines().findFirst().orElse("目标公司");
        return trim(first.length() > 100 ? first.substring(0, 100) : first);
    }

    /**
     * 从“岗位/职位：xxx”字段提取岗位名。
     *
     * @param jd 原始 JD
     * @return 岗位名，无法识别时使用保守默认值
     */
    private String extractPosition(String jd) {
        Matcher matcher = Pattern.compile("(?:岗位|职位)(?:名称)?[：:]\\s*([^\\n，,；;]{1,100})").matcher(jd);
        if (matcher.find()) {
            return trim(matcher.group(1));
        }
        return "Java 后端开发";
    }

    /**
     * 用已知技术词表从 JD 中提取技能，避免本地规则凭空生成词。
     *
     * @param jd 原始 JD
     * @return 去重后的技能列表
     */
    private List<String> extractSkills(String jd) {
        String lower = jd.toLowerCase(Locale.ROOT);
        return KNOWN_SKILLS.stream()
                .filter(skill -> lower.contains(skill.toLowerCase(Locale.ROOT)))
                .toList();
    }

    /**
     * 从 JD 文本中截取最多 5 条有意义的行作为职责亮点。
     *
     * @param jd 原始 JD
     * @return 去除空行和章节标题后的短句
     */
    private List<String> extractHighlights(String jd) {
        return jd.lines()
                .map(String::trim)
                .filter(line -> line.length() >= 6)
                .filter(line -> !line.startsWith("岗位职责") && !line.startsWith("任职要求"))
                .limit(5)
                .toList();
    }

    /**
     * 从 JD 文本中识别第一个合法日期。
     *
     * @param jd 原始 JD
     * @return 合法日期；没有或格式非法时返回 null
     */
    private LocalDate extractDate(String jd) {
        Matcher matcher = DATE_PATTERN.matcher(jd);
        if (!matcher.find()) {
            return null;
        }
        try {
            return LocalDate.of(
                    Integer.parseInt(matcher.group(1)),
                    Integer.parseInt(matcher.group(2)),
                    Integer.parseInt(matcher.group(3)));
        } catch (RuntimeException exception) {
            return null;
        }
    }

    /**
     * 将模型返回的 JD JSON 规范化。公司、岗位、技能是岗位目标的必要字段，
     * 任一为空都返回 empty，让调用方整体回退本地规则，避免“半份 AI 数据”
     * 与本地规则混在一起造成不可解释的结果。
     */
    private Optional<ParsedJd> normalizeAiJd(Map<String, Object> root, String jd) {
        String company = cleanText(root.get("company"), 100);
        String position = cleanText(root.get("position"), 100);
        List<String> skills = stringList(root.get("skills"), 80, 30);
        if (company.isBlank() || position.isBlank() || skills.isEmpty()) {
            return Optional.empty();
        }
        List<String> highlights = stringList(root.get("highlights"), 500, 5);
        if (highlights.isEmpty()) {
            highlights = extractHighlights(jd);
        }
        return Optional.of(new ParsedJd(
                company, position, skills, highlights, parseDate(root.get("deadline"))));
    }

    /**
     * 模型不可用或输出不合格时的本地兜底解析。
     *
     * <p>本地规则只做确定性提取，宁可返回保守字段，也不把未经验证的
     * 模型内容直接写入岗位目标表。</p>
     *
     * @param jd 原始 JD
     * @return 本地规则解析结果
     */
    private ParsedJd localParsedJd(String jd) {
        return new ParsedJd(
                extractCompany(jd),
                extractPosition(jd),
                extractSkills(jd),
                extractHighlights(jd),
                extractDate(jd));
    }

    /**
     * 清理模型返回值中的空白和控制字符，并限制最大长度。
     *
     * @param value     原始值
     * @param maxLength 最大字符数
     * @return 可安全写入字段的文本
     */
    private String cleanText(Object value, int maxLength) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value).replaceAll("\\s+", " ").trim();
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

    /**
     * 模型可能返回数组，也可能返回逗号分隔字符串。两种都接受，但统一去重、
     * 去空、截断，防止超长数组或重复技能污染岗位目标。
     */
    private List<String> stringList(Object value, int maxItemLength, int maxSize) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                addString(result, item, maxItemLength, maxSize);
            }
        } else if (value instanceof String text) {
            for (String item : text.split("[,，、;；\\n]")) {
                addString(result, item, maxItemLength, maxSize);
            }
        }
        return new ArrayList<>(result);
    }

    /**
     * 向结果集合添加一个经过清洗、去重和长度限制的字符串。
     *
     * @param target       目标集合
     * @param value        原始值
     * @param maxItemLength 单项最大长度
     * @param maxSize      集合最大容量
     */
    private void addString(Set<String> target, Object value, int maxItemLength, int maxSize) {
        if (target.size() >= maxSize || value == null) {
            return;
        }
        String text = cleanText(value, maxItemLength);
        if (!text.isBlank()) {
            target.add(text);
        }
    }

    /**
     * 解析模型返回的日期值，支持标准 yyyy-MM-dd 和自由文本兜底。
     *
     * @param value 模型返回的日期字段
     * @return 合法日期；空值或非法值返回 null
     */
    private LocalDate parseDate(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isBlank() || "null".equalsIgnoreCase(text)) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (RuntimeException ignored) {
            return extractDate(text);
        }
    }

    /**
     * 判断时间是否落在闭区间内，空时间视为不在窗口内。
     *
     * @param time  待判断时间
     * @param start 窗口起点（含）
     * @param end   窗口终点（含）
     * @return true 表示需要生成待办
     */
    private boolean inWindow(LocalDateTime time, LocalDateTime start, LocalDateTime end) {
        return time != null && !time.isBefore(start) && !time.isAfter(end);
    }

    /**
     * 组装一条派生待办并附带服务端排序时间。
     *
     * @param type   待办类型：exam、interview 或 deadline
     * @param record 投递记录
     * @param target 岗位目标
     * @param time   待办发生时间
     * @param now    当前时间，用于计算剩余秒数
     * @return 接口待办项
     */
    private Map<String, Object> todoItem(String type, DeliveryRecord record,
                                         JobTarget target, LocalDateTime time,
                                         LocalDateTime now) {
        long remaining = Math.max(0, Duration.between(now, time).getSeconds());
        String displayStatus;
        if (remaining > 0) {
            displayStatus = "upcoming";
        } else if ("deadline".equals(type)) {
            displayStatus = "expired";
        } else {
            displayStatus = "started";
        }
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("type", type);
        item.put("recordId", record.getId());
        item.put("company", target.getCompany());
        item.put("position", target.getPosition());
        item.put("time", time);
        item.put("remainingSeconds", remaining);
        item.put("displayStatus", displayStatus);
        // 仅供服务端排序，返回前会移除，避免污染冻结的 wire 字段集。
        item.put("sortTime", time);
        return item;
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * JD 解析的中间结果。
     *
     * @param company    公司名称
     * @param position   岗位名称
     * @param skills     技能列表，至少一项
     * @param highlights 岗位亮点
     * @param deadline   截止日期，可为空
     */
    private record ParsedJd(String company, String position,
                            List<String> skills, List<String> highlights,
                            LocalDate deadline) {
    }
}
