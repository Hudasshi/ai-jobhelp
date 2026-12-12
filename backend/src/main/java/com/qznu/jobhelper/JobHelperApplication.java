package com.qznu.jobhelper;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * AI 求职助手后端启动类。
 *
 * <p>这里集中声明三个应用级能力：Spring Boot 自动装配、定时维护任务扫描、
 * MyBatis Mapper 扫描。Mapper 只扫描带 {@link Mapper} 注解的接口，避免把普通接口
 * 误注册成数据库代理。</p>
 */
@SpringBootApplication
@EnableScheduling
@MapperScan(
        basePackages = "com.qznu.jobhelper",
        annotationClass = Mapper.class
)
public class JobHelperApplication {
    /**
     * 启动内嵌 Tomcat 和 Spring 容器。
     * @param args 命令行参数，可覆盖 application.yml 中的配置
     */
    public static void main(String[] args) {
        SpringApplication.run(JobHelperApplication.class, args);
    }

}
