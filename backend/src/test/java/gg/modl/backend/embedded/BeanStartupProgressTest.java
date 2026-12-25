package gg.modl.backend.embedded;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;

class BeanStartupProgressTest {
    private final List<Long> reported = new ArrayList<>();
    private final BeanStartupProgress progress = new BeanStartupProgress(reported::add);

    @Test
    void everyBeanOfAStartCountsAsProgress() {
        try (GenericApplicationContext context = contextWithTwoBeans()) {
            context.refresh();

            assertThat(reported).hasSizeGreaterThanOrEqualTo(2).containsOnly(0L);
        }
    }

    @Test
    void beansKeepTheBudgetTheUpdateAskedFor() {
        progress.accept(300);

        progress.postProcessAfterInitialization(new Object(), "bean");

        assertThat(reported).containsExactly(300L, 300L);
    }

    @Test
    void beansCreatedAfterTheStartReportNothing() {
        try (GenericApplicationContext context = contextWithTwoBeans()) {
            context.refresh();
            progress.finish();
            reported.clear();

            context.getAutowireCapableBeanFactory().createBean(StringBuilder.class);

            assertThat(reported).isEmpty();
        }
    }

    private GenericApplicationContext contextWithTwoBeans() {
        GenericApplicationContext context = new GenericApplicationContext();
        context.getBeanFactory().addBeanPostProcessor(progress);
        context.registerBean("first", Object.class, Object::new);
        context.registerBean("second", Object.class, Object::new);
        return context;
    }
}
