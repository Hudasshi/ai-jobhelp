package com.qznu.jobhelper.task;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qznu.jobhelper.support.config.ConfigService;
import com.qznu.jobhelper.support.quota.QuotaService;
import com.qznu.jobhelper.task.entity.AiCallLog;
import com.qznu.jobhelper.task.mapper.AiCallLogMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 真实 LangChain4j HTTP 协议 + 回环 Mock 服务，假 Key，不连接外部 AI。 */
class AiGatewayReviewTest {
    private HttpServer server;
    private ExecutorService handlers;
    private final ConfigService configs = mock(ConfigService.class);
    private final AiCallLogMapper logs = mock(AiCallLogMapper.class);
    private final AtomicInteger requests = new AtomicInteger();
    private final List<String> prompts = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private volatile long responseDelay;
    private AiGateway gateway;

    @BeforeEach
    void startLoopbackProvider() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        handlers = Executors.newCachedThreadPool();
        server.setExecutor(handlers);
        server.createContext("/v1/chat/completions", exchange -> {
            requests.incrementAndGet();
            prompts.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                Thread.sleep(responseDelay);
                String body = status == 200 ? new ObjectMapper().writeValueAsString(Map.of(
                        "id", "review", "object", "chat.completion", "created", 1,
                        "model", "review-model", "choices", List.of(Map.of("index", 0,
                                "message", Map.of("role", "assistant", "content", "{\"contentMd\":\"verified\"}"),
                                "finish_reason", "stop")))) : "{\"error\":{\"message\":\"review unavailable\",\"type\":\"server_error\"}}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        when(configs.getString("ai.model")).thenReturn("review-model");
        when(configs.getInt("ai.timeout-ms")).thenReturn(1000);
        when(configs.getInt("ai.max-input-tokens")).thenReturn(6000);
        when(configs.getInt("ai.retry.max")).thenReturn(0);
        when(configs.getDecimal(anyString())).thenReturn(BigDecimal.ZERO);
        gateway = new AiGateway(logs, configs, mock(QuotaService.class), mock(AiUsageGuard.class),
                Clock.systemUTC(), "review-fake-key", "http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
                "review-model", "never");
    }

    @AfterEach
    void closeOnlyOurProvider() {
        if (server != null) server.stop(0);
        if (handlers != null) handlers.shutdownNow();
    }

    @Test
    void successfulModelResponseIsUsedAndLogged() {
        AiGateway.AiResponse response = gateway.chat(9L, "resume_generate", "review prompt", "review-success");
        assertThat(response.text()).isEqualTo("{\"contentMd\":\"verified\"}");
        assertThat(response.degraded()).isFalse();
        assertThat(requests.get()).isEqualTo(1);
        ArgumentCaptor<AiCallLog> captured = ArgumentCaptor.forClass(AiCallLog.class);
        verify(logs).insert(captured.capture());
        assertThat(captured.getValue().getStatus()).isEqualTo("success");
        assertThat(captured.getValue().getOperationId()).isEqualTo("review-success");
    }

    @Test
    void persistentProviderFailureMustPropagateForBusinessRefund() {
        status = 503;
        assertThatThrownBy(() -> gateway.chat(9L, "resume_generate", "review prompt", "review-503"))
                .as("FR-35: 所有尝试失败需上抛，任务才会 FAIL 并退款，不能转成本地成功")
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void providerTimeoutMustNotBecomeOrdinaryBusinessSuccess() {
        responseDelay = 800;
        when(configs.getInt("ai.timeout-ms")).thenReturn(100);
        assertThatThrownBy(() -> gateway.chat(9L, "resume_generate", "review prompt", "review-timeout"))
                .as("FR-35: 模型持续超时需进入可退款的失败路径")
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void retryAttemptsMustEachWriteUsageLog() {
        status = 503;
        when(configs.getInt("ai.retry.max")).thenReturn(1);
        try { gateway.chat(9L, "resume_generate", "review prompt", "review-retry"); }
        catch (RuntimeException ignored) { }
        assertThat(requests.get()).as("确认发生真实 HTTP 重试").isGreaterThanOrEqualTo(2);
        ArgumentCaptor<AiCallLog> captured = ArgumentCaptor.forClass(AiCallLog.class);
        verify(logs, atLeastOnce()).insert(captured.capture());
        assertThat(captured.getAllValues()).as("FR-36: 每次外部尝试独立记账，不得少记重试")
                .hasSize(requests.get());
    }
}
