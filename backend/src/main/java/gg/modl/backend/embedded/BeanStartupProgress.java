package gg.modl.backend.embedded;

import java.util.function.LongConsumer;
import org.springframework.beans.factory.config.BeanPostProcessor;

final class BeanStartupProgress implements BeanPostProcessor, LongConsumer {
    private final LongConsumer host;
    private volatile long budgetSeconds;
    private volatile boolean started;

    BeanStartupProgress(LongConsumer host) {
        this.host = host;
    }

    @Override
    public void accept(long nextBudgetSeconds) {
        budgetSeconds = nextBudgetSeconds;
        host.accept(nextBudgetSeconds);
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (!started) {
            host.accept(budgetSeconds);
        }
        return bean;
    }

    void finish() {
        started = true;
    }
}
