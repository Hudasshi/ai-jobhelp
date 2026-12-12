package com.qznu.jobhelper;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "app.maintenance.enabled=false")
class JobhelperApplicationTests {

    @Test
    void contextLoads() {
    }

}
