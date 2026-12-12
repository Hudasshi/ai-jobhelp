package com.qznu.jobhelper.support.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qznu.jobhelper.support.config.entity.SystemConfig;
import com.qznu.jobhelper.support.config.mapper.SystemConfigMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统配置读取与热更新。
 *
 * <p>quota、AI 调用上限、文件保留天数等运行时参数优先读取数据库；
 * 数据库缺键时才使用这里的内置默认值。</p>
 */
@Service
public class ConfigService {

    public static final List<String> CONFIG_KEYS = List.of(
            "quota.daily.default",
            "ai.model",
            "ai.timeout-ms",
            "ai.max-input-tokens",
            "ai.retry.max",
            "ai.task.timeout-min",
            "ai.circuit.fail-rate",
            "ai.circuit.window-min",
            "ai.circuit.max-calls",
            "ai.price.input",
            "ai.price.output",
            "file.keep-days",
            "log.ai.keep-days"
    );

    private static final Map<String, String> DEFAULTS = Map.ofEntries(
            Map.entry("quota.daily.default", "50"),
            Map.entry("ai.model", "deepseek-chat"),
            Map.entry("ai.timeout-ms", "60000"),
            Map.entry("ai.max-input-tokens", "6000"),
            Map.entry("ai.retry.max", "3"),
            Map.entry("ai.task.timeout-min", "5"),
            Map.entry("ai.circuit.fail-rate", "0.5"),
            Map.entry("ai.circuit.window-min", "60"),
            Map.entry("ai.circuit.max-calls", "200"),
            Map.entry("ai.price.input", "0.000001"),
            Map.entry("ai.price.output", "0.000002"),
            Map.entry("file.keep-days", "90"),
            Map.entry("log.ai.keep-days", "180")
    );

    private final SystemConfigMapper systemConfigMapper;
    private volatile Map<String, String> cache = Map.of();

    /** 只依赖配置 Mapper；应用启动后由 refresh 方法加载数据库配置。 */
    public ConfigService(SystemConfigMapper systemConfigMapper) {
        this.systemConfigMapper = systemConfigMapper;
    }

    /**
     * 从数据库加载全部白名单配置，数据库缺项时用代码默认值补齐。
     * 整体替换 volatile 缓存，读请求不会看到半更新的配置 Map。
     */
    @PostConstruct
    public void refresh() {
        Map<String, String> loaded = new LinkedHashMap<>();
        for (SystemConfig item : systemConfigMapper.selectList(null)) {
            loaded.put(item.getConfigKey(), item.getConfigValue());
        }
        cache = Map.copyOf(loaded);
    }

    /** 读取字符串配置；未知键返回空字符串，已知键至少返回代码默认值。 */
    public String getString(String key) {
        return cache.getOrDefault(key, DEFAULTS.getOrDefault(key, ""));
    }

    /** 读取整数配置，值域校验在写入阶段完成。 */
    public int getInt(String key) {
        return Integer.parseInt(getString(key));
    }

    /** 读取长整数配置。 */
    public long getLong(String key) {
        return Long.parseLong(getString(key));
    }

    /** 读取金额/单价配置，使用 BigDecimal 避免浮点误差。 */
    public BigDecimal getDecimal(String key) {
        return new BigDecimal(getString(key));
    }

    /** 读取浮点配置，用于比例类参数。 */
    public double getDouble(String key) {
        return Double.parseDouble(getString(key));
    }

    /**
     * 管理端展示固定 13 个键，数据库缺项时也返回默认值，保证页面稳定。
     */
    public List<Map<String, Object>> listForAdmin() {
        Map<String, SystemConfig> byKey = new LinkedHashMap<>();
        for (SystemConfig item : systemConfigMapper.selectList(
                new LambdaQueryWrapper<SystemConfig>().orderByAsc(SystemConfig::getId))) {
            byKey.put(item.getConfigKey(), item);
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (String key : CONFIG_KEYS) {
            SystemConfig row = byKey.get(key);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("configKey", key);
            item.put("configValue", row == null ? DEFAULTS.get(key) : row.getConfigValue());
            item.put("valueType", valueType(key));
            item.put("remark", row == null ? defaultRemark(key) : row.getRemark());
            item.put("updatedAt", row == null ? null : row.getUpdatedAt());
            result.add(item);
        }
        return result;
    }

    /**
     * 批量更新配置。
     *
     * <p>关键顺序是“先完整校验，再写库”。如果一边校验一边 upsert，
     * 后面的键非法时前面的键可能已经落库，管理端会看到部分成功。
     * 整个方法放在一个事务里，任意写入失败都会整体回滚。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateAll(Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        List<SystemConfig> pending = new ArrayList<>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (!CONFIG_KEYS.contains(entry.getKey())) {
                throw new IllegalArgumentException("非法配置键: " + entry.getKey());
            }
            validate(entry.getKey(), entry.getValue());
            SystemConfig config = new SystemConfig();
            config.setConfigKey(entry.getKey());
            config.setConfigValue(entry.getValue());
            config.setRemark(defaultRemark(entry.getKey()));
            pending.add(config);
        }
        for (SystemConfig config : pending) {
            systemConfigMapper.upsert(config);
        }
        refreshAfterCommit();
    }

    /**
     * 单键写入入口，内部复用 updateAll 的全量校验和事务逻辑。
     */
    @Transactional(rollbackFor = Exception.class)
    public void saveOne(String key, String value) {
        updateAll(Map.of(key, value));
    }

    /**
     * 事务提交后再刷新内存缓存，避免事务回滚但缓存已经变成新值。
     */
    private void refreshAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            refresh();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        refresh();
                    }
                });
    }

    private void validate(String key, String value) {
        switch (key) {
            case "quota.daily.default" -> requireRange(value, 0, 999);
            case "ai.timeout-ms" -> requireRange(value, 1000, 600000);
            case "ai.max-input-tokens" -> requireRange(value, 100, 100000);
            case "ai.retry.max" -> requireRange(value, 0, 5);
            case "ai.task.timeout-min" -> requireRange(value, 1, 60);
            case "ai.circuit.fail-rate" -> {
                double rate = Double.parseDouble(value);
                if (rate < 0 || rate > 1) {
                    throw new IllegalArgumentException("熔断失败率必须在 0～1");
                }
            }
            case "ai.circuit.window-min" -> requireRange(value, 1, 1440);
            case "ai.circuit.max-calls" -> requireRange(value, 1, 10000);
            case "ai.price.input", "ai.price.output" -> new BigDecimal(value);
            case "file.keep-days", "log.ai.keep-days" -> requireRange(value, 1, 3650);
            default -> {
            }
        }
    }

    private void requireRange(String value, int min, int max) {
        int parsed = Integer.parseInt(value);
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException("配置值超出范围 " + min + "～" + max);
        }
    }

    private String valueType(String key) {
        if ("ai.model".equals(key)) {
            return "string";
        }
        if ("ai.circuit.fail-rate".equals(key)
                || "ai.price.input".equals(key)
                || "ai.price.output".equals(key)) {
            return "number";
        }
        return "integer";
    }

    private String defaultRemark(String key) {
        return switch (key) {
            case "quota.daily.default" -> "每用户每日 AI 配额默认值";
            case "ai.model" -> "AI 模型标识";
            case "ai.timeout-ms" -> "单次 AI 调用超时毫秒数";
            case "ai.max-input-tokens" -> "单次输入 token 上限";
            case "ai.retry.max" -> "AI 调用额外重试次数";
            case "ai.task.timeout-min" -> "异步任务超时分钟数";
            case "ai.circuit.fail-rate" -> "熔断失败率阈值";
            case "ai.circuit.window-min" -> "熔断统计窗口分钟数";
            case "ai.circuit.max-calls" -> "单用户日 AI 调用上限";
            case "ai.price.input" -> "输入 token 单价（元）";
            case "ai.price.output" -> "输出 token 单价（元）";
            case "file.keep-days" -> "上传文件保留天数";
            case "log.ai.keep-days" -> "AI 调用日志保留天数";
            default -> "";
        };
    }
}
