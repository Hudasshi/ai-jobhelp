package com.qznu.jobhelper.user.mapper;

import com.qznu.jobhelper.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.maintenance.enabled=false")
class UserMapperTest {

    @Autowired
    private UserMapper userMapper;

    @Test
    void selectAdminById() {
        User user = userMapper.selectById(1L);

        assertThat(user).isNotNull();
        assertThat(user.getUsername()).isEqualTo("admin");
        assertThat(user.getRole()).isEqualTo("admin");
    }

    @Test
    @Transactional
    void updateQuotaOverrideDoesNotIncrementGeneration() {
        User before = userMapper.selectAnyById(1L);
        assertThat(before).isNotNull();
        Long generation = before.getQuotaGeneration();

        int changed = userMapper.updateQuotaOverride(1L, 37, LocalDateTime.now());

        assertThat(changed).isEqualTo(1);
        User after = userMapper.selectAnyById(1L);
        assertThat(after.getQuotaOverride()).isEqualTo(37);
        assertThat(after.getQuotaGeneration()).isEqualTo(generation);
    }
}
