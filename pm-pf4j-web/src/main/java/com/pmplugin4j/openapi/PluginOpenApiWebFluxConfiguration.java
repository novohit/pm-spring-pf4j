package com.pmplugin4j.openapi;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.pmplugin4j.webflux.PmPluginWebFluxRequestMappingHandlerMapping;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.models.OpenAPI;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiBuilderCustomizer;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.providers.SpringWebProvider;
import org.springdoc.webflux.api.OpenApiWebfluxResource;
import org.springdoc.webflux.core.providers.SpringWebFluxProvider;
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
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.reactive.result.method.RequestMappingInfo;
import org.springframework.web.reactive.result.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.reactive.result.method.annotation.ResponseBodyResultHandler;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(OpenApiWebfluxResource.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnProperty(prefix = "springdoc.api-docs", name = "enabled", havingValue = "true", matchIfMissing = true)
@Import({PluginOpenApiSupport.Beans.class, PluginOpenApiWebFluxConfiguration.PluginDocuments.class})
public class PluginOpenApiWebFluxConfiguration {

    @Bean
    @ConditionalOnMissingBean(SpringWebProvider.class)
    SpringWebProvider pmLiveSpringWebProvider() {
        return new SpringWebFluxProvider() {
            @Override
            public Map<RequestMappingInfo, HandlerMethod> getHandlerMethods() {
                Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
                applicationContext.getBeansOfType(RequestMappingHandlerMapping.class)
                    .values()
                    .forEach(mapping -> mapping.getHandlerMethods().forEach((route, handler) -> {
                        if (!(mapping instanceof PmPluginWebFluxRequestMappingHandlerMapping)
                                || PluginOpenApiSupport.isVisible(handler)) {
                            handlers.putIfAbsent(route, handler);
                        }
                    }));
                return handlers;
            }
        };
    }

    @Bean
    OpenApiBuilderCustomizer pmPluginControllers(ObjectProvider<PmPluginWebFluxRequestMappingHandlerMapping> mappings,
            PluginOpenApiRegistrar registrar) {
        return service -> mappings.ifAvailable(mapping -> PluginOpenApiSupport
            .addPublishedControllers(service.getMappingsMap(), mapping.snapshotPluginHandlers(), registrar));
    }

    @Bean
    @ConditionalOnClass(name = "org.springdoc.webflux.ui.SwaggerConfigResource")
    PluginSwaggerWebFluxResultHandler pluginSwaggerResultHandler(
            ObjectProvider<PmPluginWebFluxRequestMappingHandlerMapping> mappings,
            ObjectProvider<ResponseBodyResultHandler> responses, SpringDocConfigProperties properties,
            PluginOpenApiRegistrar registrar) {
        return new PluginSwaggerWebFluxResultHandler(mappings, responses, properties, registrar);
    }

    // Host controller aspects may use CGLIB. Keep this class and its public endpoint method non-final.
    @Hidden
    @Lazy
    @RestController
    public static class PluginDocuments {

        private final ObjectProvider<PmPluginWebFluxRequestMappingHandlerMapping> mappings;
        private final PluginOpenApiSupport springDoc;
        private final PluginOpenApiRegistrar registrar;

        PluginDocuments(ObjectProvider<PmPluginWebFluxRequestMappingHandlerMapping> mappings,
                PluginOpenApiSupport springDoc, PluginOpenApiRegistrar registrar) {
            this.mappings = mappings;
            this.springDoc = springDoc;
            this.registrar = registrar;
        }

        @GetMapping(value = PluginOpenApiSupport.MAPPING + "/{pluginId}", produces = "application/json")
        public Mono<byte[]> document(@PathVariable("pluginId") String pluginId, ServerHttpRequest request,
                Locale locale) throws JsonProcessingException {
            PmPluginWebFluxRequestMappingHandlerMapping mapping = mappings.getIfAvailable();
            if (mapping == null || !registrar.isDocumented(pluginId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            Map<RequestMappingInfo, HandlerMethod> handlers = mapping.snapshotPluginHandlers(pluginId);
            if (handlers.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            OpenApiWebfluxResource document = new OpenApiWebfluxResource(PluginOpenApiSupport.UNGROUPED,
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
