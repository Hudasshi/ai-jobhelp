package com.qznu.jobhelper.ability.service;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AbilityFieldContractTest {

    @Test
    void educationNormalizesAndBuildsCanonicalTitle() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("school", " 泉州师范学院 ");
        raw.put("major", "软件工程");
        raw.put("degree", "本科");
        raw.put("period", "27届");
        raw.put("gpa", "");
        raw.put("course", "SpringBoot");

        AbilityFieldContract.Normalized normalized =
                AbilityFieldContract.normalize(AbilityFieldContract.EDUCATION, raw, false);

        assertThat(normalized.valid()).isTrue();
        assertThat(normalized.detail())
                .containsEntry("school", "泉州师范学院")
                .containsEntry("major", "软件工程")
                .containsEntry("period", "27届")
                .doesNotContainKey("course");
        assertThat(AbilityFieldContract.buildTitle(
                AbilityFieldContract.EDUCATION, "旧标题", normalized.detail()))
                .isEqualTo("泉州师范学院 · 软件工程 · 本科");
        assertThat(AbilityFieldContract.dedupePeriod(
                AbilityFieldContract.EDUCATION, normalized.detail())).isEqualTo("27届");
    }

    @Test
    void internshipWithoutCompanyIsRejected() {
        Map<String, Object> raw = Map.of(
                "role", "前端开发实习生",
                "period", "2024.12-2025.02",
                "description", "负责首页开发");

        AbilityFieldContract.Normalized normalized =
                AbilityFieldContract.normalize(AbilityFieldContract.INTERNSHIP, raw, false);

        assertThat(normalized.valid()).isFalse();
        assertThat(normalized.message()).contains("公司");
    }

    @Test
    void skillLevelAndYearsAreNormalized() {
        Map<String, Object> raw = Map.of("level", "熟练掌握", "years", "3年");

        AbilityFieldContract.Normalized normalized =
                AbilityFieldContract.normalize(AbilityFieldContract.SKILL, raw, false);

        assertThat(normalized.valid()).isTrue();
        assertThat(normalized.detail())
                .containsEntry("level", "熟练")
                .containsEntry("years", 3);
        assertThat(AbilityFieldContract.summary(
                AbilityFieldContract.SKILL, normalized.detail())).isEqualTo("熟练，3 年");
    }

    @Test
    void certificateRequiresDate() {
        AbilityFieldContract.Normalized normalized =
                AbilityFieldContract.normalize(AbilityFieldContract.CERTIFICATE,
                        Map.of("level", "国家级"), false);

        assertThat(normalized.valid()).isFalse();
        assertThat(normalized.message()).contains("取得时间");
    }

    @Test
    void strictModeRejectsUnknownField() {
        AbilityFieldContract.Normalized normalized =
                AbilityFieldContract.normalize(AbilityFieldContract.OTHER,
                        Map.of("description", "自我评价", "extra", "多余字段"), true);

        assertThat(normalized.valid()).isFalse();
        assertThat(normalized.message()).contains("未知字段");
    }

    @Test
    void textUsesChineseLabelsAndSkipsEmptyFields() {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("company", "漳州爱果冻科技有限公司");
        detail.put("role", "前端开发实习生");
        detail.put("tech", "Vue2、Element UI");
        detail.put("period", "2024.12-2025.02");
        detail.put("description", "负责首页与产品页开发");
        detail.put("result", "");

        assertThat(AbilityFieldContract.text(AbilityFieldContract.INTERNSHIP, detail))
                .isEqualTo("公司：漳州爱果冻科技有限公司；岗位：前端开发实习生；"
                        + "技术栈：Vue2、Element UI；时间：2024.12-2025.02；"
                        + "工作内容：负责首页与产品页开发");
    }

    @Test
    void apiSpecMatchesDocumentedRequiredFlags() {
        Map<String, Object> spec = AbilityFieldContract.apiSpec();
        @SuppressWarnings("unchecked")
        java.util.List<Map<String, Object>> types =
                (java.util.List<Map<String, Object>>) spec.get("entryTypes");

        Map<String, Object> education = types.stream()
                .filter(type -> "education".equals(type.get("entryType")))
                .findFirst().orElseThrow();
        @SuppressWarnings("unchecked")
        java.util.List<Map<String, Object>> educationFields =
                (java.util.List<Map<String, Object>>) education.get("fields");
        assertThat(educationFields.stream()
                .filter(field -> "degree".equals(field.get("key")))
                .findFirst().orElseThrow().get("required")).isEqualTo(false);

        Map<String, Object> certificate = types.stream()
                .filter(type -> "certificate".equals(type.get("entryType")))
                .findFirst().orElseThrow();
        @SuppressWarnings("unchecked")
        java.util.List<Map<String, Object>> certificateFields =
                (java.util.List<Map<String, Object>>) certificate.get("fields");
        assertThat(certificateFields)
                .allSatisfy(field -> assertThat(field.get("required")).isEqualTo(true));
    }
}
