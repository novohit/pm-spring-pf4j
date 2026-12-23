package com.pmplugin4j.openapi;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.pmplugin4j.webmvc.PmPluginRequestMappingHandlerMapping;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.models.OpenAPI;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiBuilderCustomizer;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.providers.SpringWebProvider;
import org.springdoc.webmvc.api.OpenApiWebMvcResource;
import org.springdoc.webmvc.core.providers.SpringWebMvcProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(OpenApiWebMvcResource.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "springdoc.api-docs", name = "enabled", havingValue = "true", matchIfMissing = true)
@Import({PluginOpenApiSupport.Beans.class, PluginOpenApiMvcConfiguration.PluginDocuments.class})
public class PluginOpenApiMvcConfiguration {

    @Bean
    @ConditionalOnMissingBean(SpringWebProvider.class)
    SpringWebProvider pmLiveSpringWebProvider() {
        return new SpringWebMvcProvider() {
            @Override
            public Map<RequestMappingInfo, HandlerMethod> getHandlerMethods() {
                Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
                applicationContext.getBeansOfType(RequestMappingHandlerMapping.class)
                    .values()
                    .forEach(mapping -> mapping.getHandlerMethods().forEach((route, handler) -> {
                        if (!(mapping instanceof PmPluginRequestMappingHandlerMapping)
                                || PluginOpenApiSupport.isVisible(handler)) {
                            handlers.putIfAbsent(route, handler);
                        }
                    }));
                return handlers;
            }
        };
    }

    @Bean
    OpenApiBuilderCustomizer pmPluginControllers(ObjectProvider<PmPluginRequestMappingHandlerMapping> mappings,
            PluginOpenApiRegistrar registrar) {
        return service -> mappings.ifAvailable(mapping -> PluginOpenApiSupport
            .addPublishedControllers(service.getMappingsMap(), mapping.snapshotPluginHandlers(), registrar));
    }

    @Bean
    @ConditionalOnClass(name = "org.springdoc.webmvc.ui.SwaggerConfigResource")
    PluginSwaggerUiAdvice pluginSwaggerUiAdvice(ObjectProvider<PmPluginRequestMappingHandlerMapping> mappings,
            SpringDocConfigProperties properties, PluginOpenApiRegistrar registrar) {
        return new PluginSwaggerUiAdvice(mappings, properties, registrar);
    }

    // Host controller aspects may use CGLIB. Keep this class and its public endpoint method non-final.
    @Hidden
    @Lazy
    @RestController
    public static class PluginDocuments {

        private final ObjectProvider<PmPluginRequestMappingHandlerMapping> mappings;
        private final PluginOpenApiSupport springDoc;
        private final PluginOpenApiRegistrar registrar;

        PluginDocuments(ObjectProvider<PmPluginRequestMappingHandlerMapping> mappings, PluginOpenApiSupport springDoc,
                PluginOpenApiRegistrar registrar) {
            this.mappings = mappings;
            this.springDoc = springDoc;
            this.registrar = registrar;
        }

        @GetMapping(value = PluginOpenApiSupport.MAPPING + "/{pluginId}", produces = "application/json")
        public byte[] document(@PathVariable("pluginId") String pluginId, HttpServletRequest request, Locale locale)
                throws JsonProcessingException {
            PmPluginRequestMappingHandlerMapping mapping = mappings.getIfAvailable();
            if (mapping == null || !registrar.isDocumented(pluginId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            Map<RequestMappingInfo, HandlerMethod> handlers = mapping.snapshotPluginHandlers(pluginId);
            if (handlers.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            OpenApiWebMvcResource document = new OpenApiWebMvcResource(PluginOpenApiSupport.UNGROUPED,
                    springDoc.builders(), springDoc.requests(), springDoc.responses(), springDoc.operations(),
                    springDoc.properties(), springDoc.providers(), springDoc.customizers()) {
                @Override
                protected void getPaths(Map<String, Object> controllers, Locale locale, OpenAPI openApi) {
                    handlers.values().removeIf(handler -> !PluginOpenApiSupport.isVisible(handler));
                    PluginOpenApiSupport.addControllerMarkers(controllers, handlers.values());
                    calculatePath(controllers, handlers, locale, openApi);
                }
            };
            return document.openapiJson(request, springDoc.documentPath(pluginId), locale);
        }
    }
}
