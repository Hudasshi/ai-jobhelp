package com.qznu.jobhelper.ability.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qznu.jobhelper.ability.dto.AbilityRequest;
import com.qznu.jobhelper.ability.entity.AbilityEntry;
import com.qznu.jobhelper.ability.mapper.AbilityEntryMapper;
import com.qznu.jobhelper.common.exception.BizException;
import com.qznu.jobhelper.common.exception.ForbiddenException;
import com.qznu.jobhelper.common.util.JsonUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 个人能力库业务。
 */
@Service
public class AbilityService {

    private final AbilityEntryMapper abilityMapper;
    private final JsonUtils jsonUtils;
    private final Clock clock;

    public AbilityService(AbilityEntryMapper abilityMapper, JsonUtils jsonUtils, Clock clock) {
        this.abilityMapper = abilityMapper;
        this.jsonUtils = jsonUtils;
        this.clock = clock;
    }

    /**
     * 六类条目的前端字段说明。前端据此动态生成表单，避免硬编码重复规则。
     */
    public Map<String, Object> fieldSpec() {
        return AbilityFieldContract.apiSpec();
    }

    /**
     * 新增手工能力条目。
     * <p>手工录入使用严格字段校验：类型必须属于六类之一，detail 中不允许出现
     * 未定义字段。排序号未传时自动追加到当前用户末尾。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Long userId, AbilityRequest request) {
        requireType(request.entryType());
        Map<String, Object> detail = requireDetail(request.entryType(), request.detail());
        LocalDateTime now = LocalDateTime.now(clock);
        AbilityEntry entry = new AbilityEntry();
        entry.setUserId(userId);
        entry.setEntryType(request.entryType());
        entry.setTitle(request.title().trim());
        entry.setDetailJson(jsonUtils.write(detail));
        entry.setSource("manual");
        entry.setStatus("confirmed");
        entry.setEnabled(1);
        entry.setSortNo(request.sortOrder() == null
                ? abilityMapper.nextSortNo(userId) : request.sortOrder());
        entry.setDeleted(0);
        entry.setCreatedAt(now);
        entry.setUpdatedAt(now);
        abilityMapper.insert(entry);
        return toData(entry);
    }

    /**
     * 修改本人能力条目。归属校验先于字段更新，避免通过伪造 id 修改他人数据。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Long userId, AbilityRequest request) {
        if (request.id() == null) {
            throw BizException.badRequest("缺少条目ID");
        }
        AbilityEntry entry = requireOwned(userId, request.id());
        requireType(request.entryType());
        Map<String, Object> detail = requireDetail(request.entryType(), request.detail());
        entry.setEntryType(request.entryType());
        entry.setTitle(request.title().trim());
        entry.setDetailJson(jsonUtils.write(detail));
        if (request.sortOrder() != null) {
            entry.setSortNo(request.sortOrder());
        }
        entry.setUpdatedAt(LocalDateTime.now(clock));
        abilityMapper.updateById(entry);
        return toData(entry);
    }

    /**
     * 分页查询能力库。
     *
     * <p>查询条件按“本人 + 可选类型 + 可选状态 + 可选启停 + 标题/JSON 关键词”
     * 组合，排序优先 sort_no，其次按创建时间倒序。</p>
     */
    public Map<String, Object> list(Long userId, String entryType, String status,
                                    Integer enabled, String keyword,
                                    long page, long size) {
        LambdaQueryWrapper<AbilityEntry> query = new LambdaQueryWrapper<AbilityEntry>()
                .eq(AbilityEntry::getUserId, userId)
                .eq(entryType != null && !entryType.isBlank(), AbilityEntry::getEntryType, entryType)
                .eq(status != null && !status.isBlank(), AbilityEntry::getStatus, status)
                .eq(enabled != null, AbilityEntry::getEnabled, enabled)
                .and(keyword != null && !keyword.isBlank(), wrapper -> wrapper
                        .like(AbilityEntry::getTitle, keyword)
                        .or()
                        .like(AbilityEntry::getDetailJson, keyword))
                .orderByAsc(AbilityEntry::getSortNo)
                .orderByDesc(AbilityEntry::getCreatedAt);

        long total = abilityMapper.selectCount(query);
        query.last("LIMIT " + size + " OFFSET " + ((page - 1) * size));
        List<Map<String, Object>> records = abilityMapper.selectList(query).stream()
                .map(this::toData)
                .toList();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("records", records);
        data.put("total", total);
        data.put("page", page);
        data.put("size", size);
        return data;
    }

    /** 查询单条能力，并在返回前把 detail_json 还原为对象。 */
    public Map<String, Object> get(Long userId, Long id) {
        return toData(requireOwned(userId, id));
    }

    /**
     * 逻辑删除能力条目。MyBatis-Plus 自动把 deleteById 解释为 deleted=1；
     * 并发重复删除时以数据库最终状态为准，不向调用方报错。
     */
    public void delete(Long userId, Long id) {
        AbilityEntry entry = abilityMapper.selectAnyById(id);
        if (entry == null) {
            throw BizException.notFound("能力条目不存在");
        }
        if (!entry.getUserId().equals(userId)) {
            throw ForbiddenException.forbidden();
        }
        if (Integer.valueOf(1).equals(entry.getDeleted())) {
            return;
        }
        if (abilityMapper.deleteById(id) == 0) {
            AbilityEntry latest = abilityMapper.selectAnyById(id);
            if (latest != null && Integer.valueOf(1).equals(latest.getDeleted())) {
                return;
            }
            throw new IllegalStateException("能力条目删除失败");
        }
    }

    /** 启停能力条目，只有 confirmed 状态允许切换 enabled。 */
    public void setEnabled(Long userId, Long id, Integer enabled) {
        AbilityEntry entry = requireOwned(userId, id);
        if (!"confirmed".equals(entry.getStatus())) {
            throw BizException.badRequest("待确认条目不能启停");
        }
        entry.setEnabled(enabled);
        entry.setUpdatedAt(LocalDateTime.now(clock));
        abilityMapper.updateById(entry);
    }

    /** 将 pending 条目改为 confirmed；已确认条目重复调用直接返回。 */
    public void confirm(Long userId, Long id) {
        AbilityEntry entry = requireOwned(userId, id);
        if ("confirmed".equals(entry.getStatus())) {
            return;
        }
        if (!"pending".equals(entry.getStatus())) {
            throw BizException.badRequest("只有待确认条目可以确认");
        }
        entry.setStatus("confirmed");
        entry.setUpdatedAt(LocalDateTime.now(clock));
        abilityMapper.updateById(entry);
    }

    /** 拒绝 pending 条目，等价于逻辑删除；其他状态不允许拒绝。 */
    public void reject(Long userId, Long id) {
        AbilityEntry entry = abilityMapper.selectAnyById(id);
        if (entry == null) {
            throw BizException.notFound("能力条目不存在");
        }
        if (!entry.getUserId().equals(userId)) {
            throw ForbiddenException.forbidden();
        }
        if (Integer.valueOf(1).equals(entry.getDeleted())) {
            throw BizException.badRequest("只有待确认条目可以拒绝");
        }
        if (!"pending".equals(entry.getStatus())) {
            throw BizException.badRequest("只有待确认条目可以拒绝");
        }
        abilityMapper.deleteById(entry.getId());
    }

    /**
     * 能力条目的统一归属校验入口：不存在返回 404，不属于当前用户返回 403。
     */
    public AbilityEntry requireOwned(Long userId, Long id) {
        AbilityEntry entry = abilityMapper.selectById(id);
        if (entry == null) {
            throw BizException.notFound("能力条目不存在");
        }
        if (!entry.getUserId().equals(userId)) {
            throw ForbiddenException.forbidden();
        }
        return entry;
    }

    private void requireType(String type) {
        if (!AbilityFieldContract.supports(type)) {
            throw BizException.badRequest("不支持的能力条目类型");
        }
    }

    /**
     * 手工新增/编辑必须走严格校验：未知字段、缺少必填项、非法枚举都返回 400，
     * 不能把前端写错的键悄悄存进 detail_json。
     */
    private Map<String, Object> requireDetail(String entryType, Map<String, Object> raw) {
        AbilityFieldContract.Normalized normalized =
                AbilityFieldContract.normalize(entryType, raw, true);
        if (!normalized.valid()) {
            throw BizException.badRequest(normalized.message());
        }
        return normalized.detail();
    }

    private Map<String, Object> toData(AbilityEntry entry) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", entry.getId());
        data.put("entryType", entry.getEntryType());
        data.put("title", entry.getTitle());
        data.put("detail", jsonUtils.readMap(entry.getDetailJson()));
        data.put("source", entry.getSource());
        data.put("status", entry.getStatus());
        data.put("enabled", entry.getEnabled());
        data.put("sortOrder", entry.getSortNo());
        data.put("sourceResumeId", entry.getSourceResumeId());
        data.put("sourceRawText", null);
        data.put("createdAt", entry.getCreatedAt());
        data.put("updatedAt", entry.getUpdatedAt());
        return data;
    }

}
