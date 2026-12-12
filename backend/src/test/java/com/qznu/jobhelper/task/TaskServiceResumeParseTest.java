package com.qznu.jobhelper.task;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qznu.jobhelper.ability.entity.AbilityEntry;
import com.qznu.jobhelper.ability.mapper.AbilityEntryMapper;
import com.qznu.jobhelper.common.concurrent.UserOperationCoordinator;
import com.qznu.jobhelper.common.util.JsonUtils;
import com.qznu.jobhelper.diagnosis.mapper.ResumeDiagnoseRecordMapper;
import com.qznu.jobhelper.interview.mapper.MockInterviewRecordMapper;
import com.qznu.jobhelper.resume.entity.UserResume;
import com.qznu.jobhelper.resume.mapper.UserResumeMapper;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.support.file.FileStorage;
import com.qznu.jobhelper.support.file.TextExtractor;
import com.qznu.jobhelper.support.quota.QuotaService;
import com.qznu.jobhelper.task.entity.AiTask;
import com.qznu.jobhelper.task.mapper.AiTaskMapper;
import com.qznu.jobhelper.user.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TaskServiceResumeParseTest {

    @Test
    void aiStructuredFieldsArePersistedAndPreviewUsesGroupedMarkdown() throws Exception {
        AiTaskMapper taskMapper = mock(AiTaskMapper.class);
        UserResumeMapper resumeMapper = mock(UserResumeMapper.class);
        AbilityEntryMapper abilityMapper = mock(AbilityEntryMapper.class);
        FileStorage fileStorage = mock(FileStorage.class);
        TextExtractor textExtractor = mock(TextExtractor.class);
        AiGateway aiGateway = mock(AiGateway.class);

        ObjectMapper objectMapper = new ObjectMapper();
        JsonUtils jsonUtils = new JsonUtils(objectMapper);
        TaskService service = new TaskService(
                taskMapper,
                resumeMapper,
                abilityMapper,
                mock(ResumeDiagnoseRecordMapper.class),
                mock(MockInterviewRecordMapper.class),
                mock(UserMapper.class),
                mock(QuotaService.class),
                mock(ConfigService.class),
                fileStorage,
                textExtractor,
                aiGateway,
                new AiJsonParser(jsonUtils),
                new UserOperationCoordinator(),
                jsonUtils,
                Clock.fixed(Instant.parse("2026-11-09T00:00:00Z"), ZoneId.of("Asia/Shanghai")),
                mock(java.util.concurrent.Executor.class));

        AiTask task = new AiTask();
        task.setId(34L);
        task.setUserId(2L);
        task.setTaskType("resume_parse");
        task.setInputSnapshot(objectMapper.writeValueAsString(Map.of(
                "resumeId", 33L,
                "filePath", "resume.docx",
                "extension", "docx")));

        UserResume resume = new UserResume();
        resume.setId(33L);
        resume.setUserId(2L);
        resume.setName("软件开发简历");
        resume.setStatus("parsing");
        when(resumeMapper.selectById(33L)).thenReturn(resume);
        when(fileStorage.resolve("resume.docx")).thenReturn(Path.of("resume.docx"));
        when(textExtractor.extract(any(Path.class), eq("docx")))
                .thenReturn("教育背景\n软件工程 泉州师范学院 27届\n\n"
                        + "实习经验\n前端开发(实习) 漳州爱果冻科技有限公司 2024.12-2025.02\n\n"
                        + "项目经历\n果冻企业官网 - 前后端分离项目\n\n"
                        + "专业技能\n熟练使用 Java、Spring Boot、MySQL");

        String aiJson = """
                {"entries":[
                  {"entryType":"education","title":"","fields":{
                    "school":"泉州师范学院","major":"软件工程","degree":"本科",
                    "period":"27届","gpa":""}},
                  {"entryType":"internship","title":"","fields":{
                    "company":"漳州爱果冻科技有限公司","role":"前端开发(实习)",
                    "tech":"Vue2、Vite、Element UI","period":"2024.12-2025.02",
                    "description":"负责首页与产品页开发","result":""}},
                  {"entryType":"project","title":"","fields":{
                    "name":"果冻企业官网 - 前后端分离项目","role":"前端开发",
                    "tech":"Vue2、Element UI、Spring Boot","period":"",
                    "description":"负责后台管理系统开发","result":""}},
                  {"entryType":"skill","title":"Java","fields":{"level":"熟练","years":"3"}},
                  {"entryType":"skill","title":"Java","fields":{"level":"熟练","years":"3"}},
                  {"entryType":"certificate","title":"国家励志奖学金","fields":{
                    "level":"国家级","date":"2024.11"}}
                ]}
                """;
        when(aiGateway.chat(anyLong(), eq("resume_parse"), anyString(), anyString()))
                .thenReturn(new AiGateway.AiResponse(aiJson, 100, 200, false));

        when(abilityMapper.selectList(any())).thenReturn(List.of());
        AtomicInteger sortNo = new AtomicInteger(1);
        when(abilityMapper.nextSortNo(2L)).thenAnswer(invocation -> sortNo.getAndIncrement());
        List<AbilityEntry> inserted = new ArrayList<>();
        doAnswer(invocation -> {
            AbilityEntry entry = invocation.getArgument(0);
            entry.setId(100L + inserted.size());
            inserted.add(entry);
            return 1;
        }).when(abilityMapper).insert(any(AbilityEntry.class));
        when(resumeMapper.updateById(any(UserResume.class))).thenReturn(1);

        /*
         * 解析任务已经拆成“锁外准备 + 锁内落库”两个阶段。
         * 这里按真实执行顺序调用两阶段方法，避免测试继续依赖已经删除的旧入口。
         */
        Method prepare = TaskService.class.getDeclaredMethod("prepareResumeParse", AiTask.class);
        prepare.setAccessible(true);
        Object prepared = prepare.invoke(service, task);

        Method persist = TaskService.class.getDeclaredMethod(
                "persistResumeParse", AiTask.class, prepared.getClass());
        persist.setAccessible(true);
        persist.invoke(service, task, prepared);

        assertThat(inserted).hasSize(5);
        AbilityEntry education = byType(inserted, "education");
        assertThat(education.getTitle()).isEqualTo("泉州师范学院 · 软件工程 · 本科");
        assertThat(jsonUtils.readMap(education.getDetailJson()))
                .containsEntry("school", "泉州师范学院")
                .containsEntry("major", "软件工程")
                .containsEntry("period", "27届")
                .doesNotContainKey("sourceText");

        AbilityEntry internship = byType(inserted, "internship");
        assertThat(jsonUtils.readMap(internship.getDetailJson()))
                .containsEntry("company", "漳州爱果冻科技有限公司")
                .containsEntry("role", "前端开发(实习)")
                .containsEntry("period", "2024.12-2025.02");

        AbilityEntry project = byType(inserted, "project");
        assertThat(jsonUtils.readMap(project.getDetailJson()))
                .containsEntry("name", "果冻企业官网 - 前后端分离项目")
                .containsEntry("role", "前端开发")
                .containsEntry("tech", "Vue2、Element UI、Spring Boot");

        ArgumentCaptor<UserResume> resumeCaptor = ArgumentCaptor.forClass(UserResume.class);
        verify(resumeMapper).updateById(resumeCaptor.capture());
        UserResume updated = resumeCaptor.getValue();
        assertThat(updated.getStatus()).isEqualTo("ready");
        assertThat(updated.getRawText()).contains("教育背景");
        assertThat(updated.getContentJson()).contains("\"entryId\"");
        assertThat(updated.getContentMd())
                .contains("# 软件开发简历")
                .contains("## 教育背景")
                .contains("## 实习经历")
                .contains("## 项目经历")
                .contains("## 专业技能")
                .contains("## 荣誉证书")
                .contains("国家励志奖学金：国家级，2024.11");

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiGateway).chat(eq(2L), eq("resume_parse"), promptCaptor.capture(), eq("34"));
        assertThat(promptCaptor.getValue())
                .contains("\"fields\"")
                .contains("不得编造");
    }

    private AbilityEntry byType(List<AbilityEntry> entries, String entryType) {
        return entries.stream()
                .filter(entry -> entryType.equals(entry.getEntryType()))
                .findFirst()
                .orElseThrow();
    }
}
