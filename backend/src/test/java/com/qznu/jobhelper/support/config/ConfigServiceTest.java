package com.qznu.jobhelper.support.config;

import com.qznu.jobhelper.support.config.entity.SystemConfig;
import com.qznu.jobhelper.support.config.mapper.SystemConfigMapper;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConfigServiceTest {

    @Test
    void invalidLaterValuePreventsEarlierValueFromBeingWritten() {
        SystemConfigMapper mapper = mock(SystemConfigMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of());
        ConfigService service = new ConfigService(mapper);
        service.refresh();
        clearInvocations(mapper);

        Map<String, String> values = new LinkedHashMap<>();
        values.put("quota.daily.default", "50");
        values.put("ai.timeout-ms", "not-a-number");

        assertThatThrownBy(() -> service.updateAll(values))
                .isInstanceOf(IllegalArgumentException.class);
        verify(mapper, never()).upsert(any());
    }

    @Test
    void allValuesAreValidatedBeforeAnyUpsert() {
        SystemConfigMapper mapper = mock(SystemConfigMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of());
        ConfigService service = new ConfigService(mapper);
        service.refresh();
        clearInvocations(mapper);

        service.updateAll(Map.of("quota.daily.default", "50"));

        verify(mapper, times(1)).upsert(any(SystemConfig.class));
    }
}
