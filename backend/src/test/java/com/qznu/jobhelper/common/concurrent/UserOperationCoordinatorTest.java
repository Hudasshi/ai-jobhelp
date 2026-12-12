package com.qznu.jobhelper.common.concurrent;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class UserOperationCoordinatorTest {

    private final UserOperationCoordinator coordinator = new UserOperationCoordinator();

    @Test
    void sameUserIsSerialized() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondEntered = new CountDownLatch(1);
        try {
            Future<?> first = pool.submit(() -> coordinator.runWithLock(7L, () -> {
                firstEntered.countDown();
                await(releaseFirst);
            }));
            assertThat(firstEntered.await(1, TimeUnit.SECONDS)).isTrue();

            Future<?> second = pool.submit(() ->
                    coordinator.runWithLock(7L, secondEntered::countDown));
            assertThat(secondEntered.await(200, TimeUnit.MILLISECONDS)).isFalse();

            releaseFirst.countDown();
            assertThat(secondEntered.await(1, TimeUnit.SECONDS)).isTrue();
            first.get(1, TimeUnit.SECONDS);
            second.get(1, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void lockIsReentrantForNestedBusinessCalls() {
        String value = coordinator.withLock(1L,
                () -> coordinator.withLock(1L, () -> "ok"));

        assertThat(value).isEqualTo("ok");
    }

    private void await(CountDownLatch latch) {
        try {
            latch.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }
}
