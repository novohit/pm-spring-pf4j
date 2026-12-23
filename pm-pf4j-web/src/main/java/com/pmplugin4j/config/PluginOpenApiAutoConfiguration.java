package com.pmplugin4j.config;

import com.pmplugin4j.openapi.PluginOpenApiMvcConfiguration;
import com.pmplugin4j.openapi.PluginOpenApiRegistrar;
import com.pmplugin4j.openapi.PluginOpenApiWebFluxConfiguration;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@AutoConfiguration(beforeName = {"org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration",
        "org.springdoc.webflux.core.configuration.SpringDocWebFluxConfiguration"})
@ConditionalOnWebApplication
@ConditionalOnClass(GroupedOpenApi.class)
@ConditionalOnProperty(prefix = "pm.pf4j", name = "enabled", havingValue = "true", matchIfMissing = true)
@Import({PluginOpenApiMvcConfiguration.class, PluginOpenApiWebFluxConfiguration.class})
public class PluginOpenApiAutoConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "springdoc.api-docs", name = "enabled", havingValue = "true", matchIfMissing = true)
    static BeanFactoryPostProcessor pluginOpenApiBuilderScope() {
        return factory -> {
            // Each document resource needs its own builder and locale cache, even in single-group mode.
            if (factory.containsBeanDefinition("openAPIBuilder")) {
                factory.getBeanDefinition("openAPIBuilder").setScope(ConfigurableBeanFactory.SCOPE_PROTOTYPE);
            }
        };
    }

    @Bean
    @ConditionalOnProperty(prefix = "springdoc.api-docs", name = "enabled", havingValue = "true", matchIfMissing = true)
    PluginOpenApiRegistrar pluginOpenApiRegistrar() {
        return new PluginOpenApiRegistrar();
    }
}
