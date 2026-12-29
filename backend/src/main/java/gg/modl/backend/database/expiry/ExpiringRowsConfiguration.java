package gg.modl.backend.database.expiry;

import org.springframework.beans.factory.BeanRegistrar;
import org.springframework.beans.factory.BeanRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@Import(ExpiringRowsConfiguration.ShortLivedCredentialRows.class)
public class ExpiringRowsConfiguration {
    static final class ShortLivedCredentialRows implements BeanRegistrar {
        private static final String BEAN_PREFIX = "expiringRows.";

        @Override
        public void register(BeanRegistry registry, Environment environment) {
            for (ExpiringRows rows : ShortLivedCredentials.ROWS) {
                registry.registerBean(BEAN_PREFIX + rows.table().getName(), ExpiringRows.class, spec -> spec.supplier(context -> rows));
            }
        }
    }
}
