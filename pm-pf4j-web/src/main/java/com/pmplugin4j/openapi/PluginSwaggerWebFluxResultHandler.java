package com.pmplugin4j.openapi;

import com.pmplugin4j.webflux.PmPluginWebFluxRequestMappingHandlerMapping;
import java.util.List;
import java.util.Map;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.web.reactive.HandlerResult;
import org.springframework.web.reactive.HandlerResultHandler;
import org.springframework.web.reactive.result.method.annotation.ResponseBodyResultHandler;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

final class PluginSwaggerWebFluxResultHandler implements HandlerResultHandler, Ordered {

    // Run just before WebFlux's standard ResponseBodyResultHandler (order 100).
    private static final int ORDER = 99;
    private static final String SWAGGER_CONFIG = "org.springdoc.webflux.ui.SwaggerConfigResource";
    private final ObjectProvider<PmPluginWebFluxRequestMappingHandlerMapping> mappings;
    private final ObjectProvider<ResponseBodyResultHandler> responses;
    private final SpringDocConfigProperties springDocProperties;
    private final PluginOpenApiRegistrar registrar;

    PluginSwaggerWebFluxResultHandler(ObjectProvider<PmPluginWebFluxRequestMappingHandlerMapping> mappings,
            ObjectProvider<ResponseBodyResultHandler> responses, SpringDocConfigProperties springDocProperties,
            PluginOpenApiRegistrar registrar) {
        this.mappings = mappings;
        this.responses = responses;
        this.springDocProperties = springDocProperties;
        this.registrar = registrar;
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public boolean supports(HandlerResult result) {
        return SWAGGER_CONFIG.equals(result.getReturnTypeSource().getContainingClass().getName());
    }

    @Override
    public Mono<Void> handleResult(ServerWebExchange exchange, HandlerResult result) {
        PmPluginWebFluxRequestMappingHandlerMapping mapping = mappings.getIfAvailable();
        if (mapping == null) {
            return responses.getObject().handleResult(exchange, result);
        }
        List<String> pluginIds = PluginSwaggerGroups.publishedIds(mapping.snapshotPluginsWithRoutes(), registrar);
        if (pluginIds.isEmpty()) {
            return responses.getObject().handleResult(exchange, result);
        }
        String requestPath = exchange.getRequest().getURI().getRawPath();
        String docsPath = springDocProperties.getApiDocs().getPath();
        Object original = result.getReturnValue();
        Object body = original instanceof Mono<?> publisher
                ? publisher.map(value -> addGroups(value, pluginIds, requestPath, docsPath))
                : addGroups(original, pluginIds, requestPath, docsPath);
        HandlerResult amended = new HandlerResult(result.getHandler(), body, result.getReturnTypeSource(),
                result.getBindingContext());
        amended.setExceptionHandler(result.getExceptionHandler());
        return responses.getObject().handleResult(exchange, amended);
    }

    private static Object addGroups(Object body, List<String> pluginIds, String path, String docsPath) {
        if (body instanceof Map<?, ?> settings) {
            return PluginSwaggerGroups.addGroups(settings, pluginIds, path, docsPath);
        }
        return body;
    }
}
