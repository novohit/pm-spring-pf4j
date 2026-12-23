package com.pmplugin4j.openapi;

import io.swagger.v3.oas.annotations.Hidden;
import java.util.Collection;
import java.util.Map;
import org.springdoc.api.AbstractOpenApiResource;
import org.springdoc.core.customizers.SpringDocCustomizers;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.providers.SpringDocProviders;
import org.springdoc.core.service.AbstractRequestService;
import org.springdoc.core.service.GenericResponseService;
import org.springdoc.core.service.OpenAPIService;
import org.springdoc.core.service.OperationService;
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

record PluginOpenApiSupport(ObjectFactory<OpenAPIService> builders, AbstractRequestService requests,
        GenericResponseService responses, OperationService operations, SpringDocConfigProperties properties,
        SpringDocProviders providers, SpringDocCustomizers customizers) {

    // GroupedOpenApi requires nonblank names. An empty internal name cannot select a host group's filters.
    static final String UNGROUPED = "";
    static final String PLUGIN_PATH = "/plugins";
    private static final Object PLUGIN_CONTROLLER = new Object();

    static final String MAPPING = "${springdoc.api-docs.path:/v3/api-docs}" + PLUGIN_PATH;

    String documentPath(String pluginId) {
        return properties.getApiDocs().getPath() + PLUGIN_PATH + "/" + pluginId;
    }

    static void addPublishedControllers(Map<String, Object> controllers,
            Map<String, ? extends Map<?, HandlerMethod>> pluginHandlers, PluginOpenApiRegistrar registrar) {
        controllers.values().removeIf(value -> value == PLUGIN_CONTROLLER);
        pluginHandlers.forEach((id, handlers) -> {
            if (registrar.isDocumented(id)) {
                addControllerMarkers(controllers, handlers.values());
            }
        });
    }

    static void addControllerMarkers(Map<String, Object> controllers, Collection<HandlerMethod> handlers) {
        for (HandlerMethod handler : handlers) {
            Object bean = handler.getBean();
            if (!(bean instanceof String) && isVisible(handler)) {
                // SpringDoc checks the key against HandlerMethod#getBean().toString().
                controllers.putIfAbsent(bean.toString(), PLUGIN_CONTROLLER);
            }
        }
    }

    static boolean isVisible(HandlerMethod handler) {
        Class<?> controllerType = handler.getBeanType();
        return !AnnotatedElementUtils.hasAnnotation(controllerType, Hidden.class)
                && !AbstractOpenApiResource.isHiddenRestControllers(controllerType);
    }

    @Configuration(proxyBeanMethods = false)
    static class Beans {

        @Bean
        @Lazy
        // SpringDoc auto-configures the concrete RequestService for the active web stack.
        @SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
        PluginOpenApiSupport pmPluginOpenApiSupport(ObjectProvider<OpenAPIService> builders,
                AbstractRequestService requests, GenericResponseService responses, OperationService operations,
                SpringDocConfigProperties properties, SpringDocProviders providers, SpringDocCustomizers customizers) {
            return new PluginOpenApiSupport(builders, requests, responses, operations, properties, providers,
                    customizers);
        }
    }
}
