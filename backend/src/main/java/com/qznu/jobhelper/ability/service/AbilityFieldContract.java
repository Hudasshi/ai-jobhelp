package com.qznu.jobhelper.ability.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 六类能力条目的唯一字段契约。
 *
 * <p>能力库、简历解析和前端动态表单必须共用这里定义的字段名、必填规则和
 * 长度限制。否则 AI 返回的字段与前端表单键不一致时，页面就会出现“条目标题
 * 有了，但公司、岗位、学校等输入框全是空”的假成功。</p>
 */
public final class AbilityFieldContract {

    public static final String EDUCATION = "education";
    public static final String INTERNSHIP = "internship";
    public static final String PROJECT = "project";
    public static final String SKILL = "skill";
    public static final String CERTIFICATE = "certificate";
    public static final String OTHER = "other";

    private static final List<String> TYPE_ORDER = List.of(
            EDUCATION, INTERNSHIP, PROJECT, SKILL, CERTIFICATE, OTHER);
    private static final Map<String, String> TYPE_LABELS = new LinkedHashMap<>();
    private static final Map<String, String> SECTION_TITLES = new LinkedHashMap<>();
    private static final Map<String, List<FieldSpec>> FIELDS = new LinkedHashMap<>();
    private static final List<String> SKILL_LEVEL_ORDER = List.of("了解", "熟悉", "熟练", "精通");
    private static final Set<String> SKILL_LEVELS = Set.copyOf(SKILL_LEVEL_ORDER);
    private static final Pattern YEAR_PATTERN = Pattern.compile("(\\d{1,3})");

    static {
        TYPE_LABELS.put(EDUCATION, "教育经历");
        TYPE_LABELS.put(INTERNSHIP, "实习经历");
        TYPE_LABELS.put(PROJECT, "项目经历");
        TYPE_LABELS.put(SKILL, "技能");
        TYPE_LABELS.put(CERTIFICATE, "证书");
        TYPE_LABELS.put(OTHER, "其他");

        SECTION_TITLES.put(EDUCATION, "教育背景");
        SECTION_TITLES.put(INTERNSHIP, "实习经历");
        SECTION_TITLES.put(PROJECT, "项目经历");
        SECTION_TITLES.put(SKILL, "专业技能");
        SECTION_TITLES.put(CERTIFICATE, "荣誉证书");
        SECTION_TITLES.put(OTHER, "其他信息");

        /*
         * 字段顺序与需求文档 §7.2 保持一致。required 也只以文档为准：
         * 教育要求学校/专业/时间，实习要求公司/岗位/时间，项目要求名称/角色。
         */
        FIELDS.put(EDUCATION, List.of(
                field("school", "学校", "text", true, 100),
                field("major", "专业", "text", true, 100),
                field("degree", "学历", "text", false, 100),
                field("period", "时间", "text", true, 100),
                field("gpa", "GPA", "text", false, 100)));
        FIELDS.put(INTERNSHIP, List.of(
                field("company", "公司", "text", true, 200),
                field("role", "岗位", "text", true, 200),
                field("tech", "技术栈", "text", false, 200),
                field("period", "时间", "text", true, 200),
                field("description", "工作内容", "textarea", false, 2000),
                field("result", "成果", "textarea", false, 200)));
        FIELDS.put(PROJECT, List.of(
                field("name", "项目名称", "text", true, 200),
                field("role", "角色", "text", true, 200),
                field("tech", "技术栈", "text", false, 200),
                field("period", "时间", "text", false, 200),
                field("description", "项目描述", "textarea", false, 2000),
                field("result", "成果", "textarea", false, 200)));
        FIELDS.put(SKILL, List.of(
                field("level", "掌握程度", "text", true, 20, SKILL_LEVEL_ORDER),
                field("years", "使用年限", "number", false, 80)));
        FIELDS.put(CERTIFICATE, List.of(
                field("level", "级别", "text", true, 50),
                field("date", "取得时间", "text", true, 20)));
        FIELDS.put(OTHER, List.of(
                field("description", "说明", "textarea", true, 2000)));
    }

    private AbilityFieldContract() {
    }

    /**
     * 字段定义。type 供前端决定普通输入、文本域或数字输入。
     *
     * @param key        数据库 detail JSON 中使用的稳定键名
     * @param label      前端表单和简历预览使用的中文标签
     * @param type       text、textarea 或 number
     * @param required   是否要求用户必须填写
     * @param maxLength  单字段最大字符数，写入前会截断
     * @param enumValues 可选枚举值；空列表表示不限制
     */
    public record FieldSpec(String key, String label, String type, boolean required,
                            int maxLength, List<String> enumValues) {
    }

    /**
     * 规范化结果。invalid 时不写库，由调用方决定是返回 400 还是计为 skipped。
     *
     * @param valid   是否通过字段契约校验
     * @param message 校验失败时的可读原因
     * @param detail  通过校验并完成清洗后的明细
     */
    public record Normalized(boolean valid, String message, Map<String, Object> detail) {
        private static Normalized invalid(String message) {
            return new Normalized(false, message, Map.of());
        }

        private static Normalized ok(Map<String, Object> detail) {
            return new Normalized(true, "", detail);
        }
    }

    /**
     * 判断条目类型是否属于六类能力条目。
     *
     * @param entryType 待判断的类型
     * @return true 表示存在对应字段定义
     */
    public static boolean supports(String entryType) {
        return FIELDS.containsKey(entryType);
    }

    /**
     * 返回条目的中文类型名，未知类型原样返回。
     *
     * @param entryType 条目类型
     * @return 前端展示用标签
     */
    public static String typeLabel(String entryType) {
        return TYPE_LABELS.getOrDefault(entryType, entryType);
    }

    /**
     * 返回该类型在简历预览中的章节标题。
     *
     * @param entryType 条目类型
     * @return 章节标题；未知类型退化为类型标签
     */
    public static String sectionTitle(String entryType) {
        return SECTION_TITLES.getOrDefault(entryType, typeLabel(entryType));
    }

    /**
     * 返回固定的类型展示顺序，避免不同前端页面顺序不一致。
     *
     * @return 不可变的六类类型顺序
     */
    public static List<String> typeOrder() {
        return TYPE_ORDER;
    }

    /**
     * 返回指定类型的字段定义集合。
     *
     * @param entryType 条目类型
     * @return 字段定义；未知类型返回空列表
     */
    public static List<FieldSpec> fields(String entryType) {
        return FIELDS.getOrDefault(entryType, List.of());
    }

    /**
     * 生成前端 field-spec 接口的返回结构。
     *
     * <p>响应中的顺序和 required 标记直接来自这份契约，前端不再复制一份
     * 校验规则，避免新增字段时前后端不同步。</p>
     *
     * @return 包含 entryTypes 数组的 Map，可直接序列化为 JSON
     */
    public static Map<String, Object> apiSpec() {
        List<Map<String, Object>> types = new ArrayList<>();
        for (String entryType : TYPE_ORDER) {
            Map<String, Object> type = new LinkedHashMap<>();
            type.put("entryType", entryType);
            type.put("label", typeLabel(entryType));
            type.put("fields", fields(entryType).stream().map(spec -> {
                Map<String, Object> field = new LinkedHashMap<>();
                field.put("key", spec.key());
                field.put("label", spec.label());
                field.put("type", spec.type());
                field.put("required", spec.required());
                field.put("maxLength", spec.maxLength());
                field.put("enumValues", spec.enumValues());
                return field;
            }).toList());
            types.add(type);
        }
        return Map.of("entryTypes", types);
    }

    /**
     * 校验并清理一条明细。
     *
     * @param entryType   六类之一
     * @param raw         模型或前端提交的原始字段
     * @param strict      true：手工新增/编辑，未知键和非法可选值直接报错；
     *                    false：AI 导入，未知键过滤、非法可选值清空，尽量保留可用条目
     * @return 规范化结果；strict 失败时 detail 为空 Map
     */
    public static Normalized normalize(String entryType, Map<String, Object> raw, boolean strict) {
        List<FieldSpec> specs = FIELDS.get(entryType);
        if (specs == null) {
            return Normalized.invalid("不支持的能力条目类型");
        }
        Map<String, Object> input = raw == null ? Map.of() : raw;
        Set<String> allowed = new LinkedHashSet<>();
        specs.forEach(spec -> allowed.add(spec.key()));
        if (strict) {
            for (String key : input.keySet()) {
                if (!allowed.contains(key)) {
                    return Normalized.invalid("包含未知字段：" + key);
                }
            }
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        for (FieldSpec spec : specs) {
            String value = clean(input.get(spec.key()));
            if (value.isBlank()) {
                if (spec.required()) {
                    return Normalized.invalid("缺少必填字段：" + spec.label());
                }
                detail.put(spec.key(), "");
                continue;
            }

            if (SKILL.equals(entryType) && "level".equals(spec.key())) {
                String level = normalizeSkillLevel(value);
                if (level == null) {
                    return Normalized.invalid("掌握程度只能是了解/熟悉/熟练/精通");
                }
                value = level;
            }

            if ("years".equals(spec.key())) {
                Integer years = parseYears(value);
                if (years == null) {
                    if (strict) {
                        return Normalized.invalid("使用年限必须是 0～80 的整数");
                    }
                    detail.put(spec.key(), "");
                    continue;
                }
                detail.put(spec.key(), years);
                continue;
            }

            if (value.length() > spec.maxLength()) {
                value = truncate(value, spec.maxLength());
            }
            detail.put(spec.key(), value);
        }
        return Normalized.ok(detail);
    }

    /**
     * 用结构化字段生成规范标题，确保标题与表单字段来自同一份数据。
     *
     * @param entryType 条目类型
     * @param rawTitle  用户或模型提供的原始标题
     * @param detail    已规范化的明细
     * @return 非空标题；字段不足时回退到 rawTitle
     */
    public static String buildTitle(String entryType, String rawTitle, Map<String, Object> detail) {
        String fallback = clean(rawTitle);
        String title = switch (entryType) {
            case EDUCATION -> join(" · ",
                    detail.get("school"), detail.get("major"), detail.get("degree"));
            case INTERNSHIP -> join(" · ", detail.get("company"), detail.get("role"));
            case PROJECT -> clean(detail.get("name"));
            case SKILL, CERTIFICATE -> fallback;
            case OTHER -> firstNonBlank(fallback,
                    abbreviate(clean(detail.get("description")), 40));
            default -> fallback;
        };
        return firstNonBlank(title, fallback);
    }

    /**
     * 去重时使用的时间段：证书用 date，技能/其他没有时间段。
     *
     * @param entryType 条目类型
     * @param detail    条目明细
     * @return 用于去重比较的时间文本
     */
    public static String dedupePeriod(String entryType, Map<String, Object> detail) {
        return switch (entryType) {
            case CERTIFICATE -> clean(detail.get("date"));
            case SKILL, OTHER -> "";
            default -> clean(detail.get("period"));
        };
    }

    /**
     * 把一条明细渲染成简历快照里的 text 字段。
     *
     * <p>按字段契约顺序拼接“标签：值”，缺失字段不会留下空占位，保证
     * 简历快照与能力库明细使用同一套展示语义。</p>
     *
     * @param entryType 条目类型
     * @param detail    条目明细
     * @return 以中文分号分隔的单行文本
     */
    public static String text(String entryType, Map<String, Object> detail) {
        StringBuilder builder = new StringBuilder();
        for (FieldSpec spec : fields(entryType)) {
            String value = clean(detail.get(spec.key()));
            if (value.isBlank()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append("；");
            }
            builder.append(spec.label()).append("：").append(value);
        }
        return builder.toString();
    }

    /**
     * 技能、证书在预览里适合压缩成一行，避免每条都占一个大标题。
     *
     * @param entryType 条目类型
     * @param detail    条目明细
     * @return 技能/证书摘要；其他类型返回空字符串
     */
    public static String summary(String entryType, Map<String, Object> detail) {
        if (SKILL.equals(entryType)) {
            String years = clean(detail.get("years"));
            return join("，", clean(detail.get("level")),
                    years.isBlank() ? "" : years + " 年");
        }
        if (CERTIFICATE.equals(entryType)) {
            return join("，", clean(detail.get("level")), clean(detail.get("date")));
        }
        return "";
    }

    /**
     * 预览时标题里已经包含的字段不再重复展示。
     *
     * @param entryType 条目类型
     * @return 过滤掉重复标题字段后的字段定义
     */
    public static List<FieldSpec> markdownFields(String entryType) {
        Set<String> hidden = switch (entryType) {
            case EDUCATION -> Set.of("school", "major", "degree");
            case INTERNSHIP -> Set.of("company", "role");
            case PROJECT -> Set.of("name");
            case OTHER -> Set.of();
            default -> Set.of();
        };
        return fields(entryType).stream()
                .filter(spec -> !hidden.contains(spec.key()))
                .toList();
    }

    /**
     * 清理控制字符并压缩空白。数据库和前端都只保存可读文本。
     *
     * @param value 任意原始值
     * @return 去除换行外控制字符、压缩空白后的文本；集合和 Map 统一视为空
     */
    public static String clean(Object value) {
        if (value == null || value instanceof Map<?, ?> || value instanceof Iterable<?>) {
            return "";
        }
        String text;
        if (value instanceof BigDecimal decimal) {
            text = decimal.stripTrailingZeros().toPlainString();
        } else {
            text = String.valueOf(value);
        }
        return text.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static FieldSpec field(String key, String label, String type,
                                   boolean required, int maxLength) {
        return new FieldSpec(key, label, type, required, maxLength, List.of());
    }

    private static FieldSpec field(String key, String label, String type,
                                   boolean required, int maxLength, List<String> enumValues) {
        return new FieldSpec(key, label, type, required, maxLength, enumValues);
    }

    /**
     * 将模型输出的“熟练/掌握/expert”等表述归一为固定四档。
     *
     * @param value 原始掌握程度
     * @return 固定枚举值；无法识别时返回 null
     */
    private static String normalizeSkillLevel(String value) {
        String text = clean(value);
        if (SKILL_LEVELS.contains(text)) {
            return text;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (text.contains("精通") || lower.contains("expert")) {
            return "精通";
        }
        if (text.contains("熟练") || text.contains("掌握") || lower.contains("proficient")) {
            return "熟练";
        }
        if (text.contains("熟悉") || lower.contains("familiar")) {
            return "熟悉";
        }
        if (text.contains("了解") || lower.contains("basic")) {
            return "了解";
        }
        return null;
    }

    private static Integer parseYears(String value) {
        Matcher matcher = YEAR_PATTERN.matcher(clean(value));
        if (!matcher.find()) {
            return null;
        }
        int years = Integer.parseInt(matcher.group(1));
        return years >= 0 && years <= 80 ? years : null;
    }

    private static String truncate(String value, int maxLength) {
        if (value.length() <= maxLength) {
            return value;
        }
        int keep = Math.max(0, maxLength - 2);
        String head = value.substring(0, keep);
        int sentenceEnd = Math.max(
                Math.max(head.lastIndexOf('。'), head.lastIndexOf('！')),
                Math.max(head.lastIndexOf('？'), head.lastIndexOf('.')));
        if (sentenceEnd >= keep / 2) {
            head = head.substring(0, sentenceEnd + 1);
        }
        return head + "……";
    }

    private static String abbreviate(String value, int maxLength) {
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, Math.max(0, maxLength - 1)) + "…";
    }

    private static String join(String delimiter, Object... values) {
        StringBuilder builder = new StringBuilder();
        for (Object value : values) {
            String text = clean(value);
            if (text.isBlank()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(delimiter);
            }
            builder.append(text);
        }
        return builder.toString();
    }

    private static String firstNonBlank(String first, String second) {
        return first == null || first.isBlank() ? (second == null ? "" : second) : first;
    }
}
